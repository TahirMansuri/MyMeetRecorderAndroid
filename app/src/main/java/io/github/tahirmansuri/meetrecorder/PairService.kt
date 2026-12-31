package io.github.tahirmansuri.meetrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import io.github.muntashirakon.adb.android.AdbMdns
import kotlin.concurrent.thread

/** Takes the pairing code in a notification, because the settings page that shows it closes when one leaves it. */
class PairService : Service() {
    private var finder: AdbMdns? = null
    @Volatile private var host: String? = null
    @Volatile private var port = -1
    @Volatile private var busy = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val typed = intent?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence("code")?.toString() ?: intent?.getStringExtra("code")
        startForeground(ID, note("जोड़ रहे हैं…", "कुछ सेकंड रुकें", false), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (busy) return START_NOT_STICKY
        busy = true
        val keep = intent?.getBooleanExtra("keep", false) == true
        thread {
            try { work(typed, keep) } finally { busy = false }
        }
        return START_NOT_STICKY
    }

    private fun work(typed: String?, keep: Boolean) {
        val link = AdbLink.get(this)
        val store = getSharedPreferences("pairing", Context.MODE_PRIVATE)
        var step = "पेयरिंग"
        try {
            if (typed != null) {
                // Usually only the code. "41234 123456" gives the port as well, if the phone does not announce it.
                val numbers = Regex("\\d+").findAll(typed).map { it.value }.toList()
                val code = numbers.lastOrNull { it.length == 6 } ?: numbers.joinToString("").takeIf { it.length == 6 }
                    ?: throw IllegalArgumentException("कोड 6 अंकों का होता है")
                val given = if (numbers.size > 1) numbers.first { it != code }.toInt() else port
                check(given > 0) { "कोड वाला पेज खुला नहीं है" }
                Now.note("pairing on port $given")
                link.pair(host ?: "127.0.0.1", given, code)
                store.edit().putBoolean("done", true).apply()
                Now.note("paired")
            }
            // Pairing lasts, so after a later failure only the connection has to be tried again.
            if (typed != null || store.getBoolean("done", false)) {
                step = "जुड़ाव"
                // Two searches at once disturb each other on some phones.
                finder?.stop()
                finder = null
                show(note("जोड़ रहे हैं…", "Wireless debugging ऑन रहने दें", false))
                link.finishPairing()
                done(link, keep)
                return
            }
            wait(null)
        } catch (error: Throwable) {
            val what = error.message ?: error.javaClass.simpleName
            Now.note("$step: $error")
            state = "FAILED: $step: $what"
            link.leave()
            if (step == "जुड़ाव" && store.getBoolean("done", false)) retry(what) else wait("$step नहीं हुआ: $what")
        }
    }

    private fun done(link: AdbLink, keep: Boolean) {
        finder?.stop()
        link.leave()
        if (!keep) Switches.turnOff(this)
        state = "DONE"
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)
            .notify(ID + 1, note("हो गया!", "Meet Recorder खोलें। Developer options अब बंद हैं।", false, false))
        stopSelf()
    }

    /** The code was right, so only the connection is tried again. */
    private fun retry(problem: String) {
        val again = PendingIntent.getForegroundService(this, 3, Intent(this, PairService::class.java).setAction("retry"), PendingIntent.FLAG_IMMUTABLE)
        val text = "पेयरिंग हो चुकी है, नया कोड नहीं चाहिए। Wi-Fi और Wireless debugging ऑन रखकर \"फिर कोशिश करें\" दबाएँ।\n\n($problem)"
        show(Notification.Builder.recoverBuilder(this, note("जुड़ाव नहीं बना", text, false))
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.small), "फिर कोशिश करें", again).build())
            .setOnlyAlertOnce(false).build())
    }

    /** Looks for the page with the code afresh each time, because every page has a new port. */
    private fun wait(problem: String?) {
        if (problem == null) state = "WAITING"
        finder?.stop()
        host = null
        port = -1
        val before = problem?.let { "$it\n\n" }.orEmpty()
        show(note(if (problem == null) "कोड वाला पेज खोलें" else "नहीं जुड़ा, नया कोड खोलें",
            before + "Wireless debugging → Pair device with pairing code", false))
        finder = AdbMdns(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { address, found ->
            if (busy && found <= 0) return@AdbMdns
            host = address?.hostAddress
            port = found
            show(if (found > 0) note("अब 6 अंकों का कोड डालें", before + "नीचे \"कोड डालें\" दबाएँ। कोड वाला पेज खुला रहने दें।", true)
                else note("कोड वाला पेज खोलें", before + "Wireless debugging → Pair device with pairing code", false))
        }.apply { start() }
    }

    override fun onDestroy() {
        finder?.stop()
        super.onDestroy()
    }

    private fun show(note: Notification) = getSystemService(NotificationManager::class.java).notify(ID, note)

    private fun note(title: String, text: String, asks: Boolean, stays: Boolean = true): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("pair", "सेटअप", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, "pair").setSmallIcon(R.drawable.small).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setOngoing(stays).setAutoCancel(!stays).setOnlyAlertOnce(!asks)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (asks) {
            // The system writes the typed code into this intent, so it has to be changeable.
            val answer = PendingIntent.getForegroundService(this, 1, Intent(this, PairService::class.java),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.small), "कोड डालें", answer)
                .addRemoteInput(RemoteInput.Builder("code").setLabel("6 अंकों का कोड").build()).build())
        }
        return builder.build()
    }

    companion object {
        private const val ID = 7
        @Volatile var state = ""
        fun start(context: Context) { context.startForegroundService(Intent(context, PairService::class.java)) }
    }
}
