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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val code = intent?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence("code")?.toString()?.filter { it.isDigit() }
        if (code == null) {
            state = "WAITING"
            startForeground(ID, note("कोड वाला पेज खोलें", "Wireless debugging → Pair device with pairing code", false), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            finder?.stop()
            finder = AdbMdns(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { address, found ->
                host = address?.hostAddress
                port = found
                val ready = found > 0
                show(note(if (ready) "अब 6 अंकों का कोड डालें" else "कोड वाला पेज खोलें",
                    if (ready) "नीचे \"कोड डालें\" दबाएँ" else "Wireless debugging → Pair device with pairing code", ready))
            }.apply { start() }
        } else {
            startForeground(ID, note("जोड़ रहे हैं…", "कुछ सेकंड रुकें", false), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            thread { pair(code) }
        }
        return START_NOT_STICKY
    }

    private fun pair(code: String) {
        try {
            val link = AdbLink.get(this)
            check(port > 0) { "कोड वाला पेज बंद हो गया था" }
            link.pair(host ?: "127.0.0.1", port, code)
            finder?.stop()
            link.finishPairing()
            link.leave()
            Switches.turnOff(this)
            state = "DONE"
            stopForeground(STOP_FOREGROUND_REMOVE)
            getSystemService(NotificationManager::class.java).notify(ID + 1, note("हो गया!", "Meet Recorder खोलें। Developer options अब बंद हैं।", false))
            stopSelf()
        } catch (error: Throwable) {
            state = "FAILED: ${error.message ?: error.javaClass.simpleName}"
            show(note("नहीं जुड़ा, फिर कोशिश करें", "नया कोड खोलकर डालें। (${error.message ?: error.javaClass.simpleName})", true))
        }
    }

    override fun onDestroy() {
        finder?.stop()
        super.onDestroy()
    }

    private fun show(note: Notification) = getSystemService(NotificationManager::class.java).notify(ID, note)

    private fun note(title: String, text: String, asks: Boolean): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("pair", "सेटअप", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, "pair").setSmallIcon(R.drawable.small).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(!asks)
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
