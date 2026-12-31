package io.github.tahirmansuri.meetrecorder

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import io.github.tahirmansuri.meetrecorder.shell.ShellService
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File

/** One page: get Shizuku ready, run the test during a call, and see what was heard. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var page: LinearLayout
    private var player: MediaPlayer? = null
    private var startedAt = 0L
    private var problem: String? = null
    private val folder by lazy { File(getExternalFilesDir(null), "test").apply { mkdirs() } }
    private val report get() = File(folder, "report.json")

    private val binderChange = Shizuku.OnBinderReceivedListener { handler.post { show() } }
    private val binderGone = Shizuku.OnBinderDeadListener { handler.post { show() } }
    private val permission = Shizuku.OnRequestPermissionResultListener { _, _ -> handler.post { show() } }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val space = (20 * resources.displayMetrics.density).toInt()
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(space, space, space, space)
        }
        setContentView(ScrollView(this).apply {
            addView(page)
            fitsSystemWindows = true
        })
        Shizuku.addBinderReceivedListenerSticky(binderChange)
        Shizuku.addBinderDeadListener(binderGone)
        Shizuku.addRequestPermissionResultListener(permission)
    }

    override fun onResume() {
        super.onResume()
        show()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderChange)
        Shizuku.removeBinderDeadListener(binderGone)
        Shizuku.removeRequestPermissionResultListener(permission)
        handler.removeCallbacksAndMessages(null)
        player?.release()
        super.onDestroy()
    }

    // MARK: the page

    private fun text(value: String, size: Float = 16f, color: Int? = null) = TextView(this).apply {
        text = value
        textSize = size
        color?.let { setTextColor(it) }
        setPadding(0, 10, 0, 10)
        setTextIsSelectable(true)
        page.addView(this)
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 16f
        setOnClickListener { action() }
        page.addView(this, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun show() {
        handler.removeCallbacksAndMessages(null)
        page.removeAllViews()
        text("Meet Recorder: आवाज़ का टेस्ट", 24f)
        problem?.let { text(it, color = Color.rgb(230, 80, 70)) }

        val installed = try { packageManager.getPackageInfo("moe.shizuku.privileged.api", 0); true } catch (_: Exception) { false }
        val alive = Shizuku.pingBinder()
        when {
            !installed -> {
                text("1. पहले Shizuku ऐप इंस्टॉल करें।")
                button("Play Store खोलें") { open("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api") }
            }
            !alive -> {
                text("2. Shizuku चालू नहीं है। उसे खोलकर \"Start via Wireless debugging\" से चालू करें, फिर यहाँ लौटें।")
                button("Shizuku खोलें") { packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let(::startActivity) }
            }
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> {
                text("3. इस ऐप को Shizuku इस्तेमाल करने की इजाज़त दें।")
                button("इजाज़त दें") { Shizuku.requestPermission(1) }
            }
            isRunning() -> {
                val left = LENGTH - (System.currentTimeMillis() - startedAt) / 1000
                text("टेस्ट चल रहा है…", 20f)
                text("कॉल पर वापस जाएँ। दोनों लोग बीच-बीच में बोलते रहें।\n\nबचा समय: ${maxOf(0, left)} सेकंड")
                handler.postDelayed({ show() }, 1000)
            }
            else -> {
                text("तैयार है। किसी को बताकर WhatsApp या Google Meet पर कॉल करें, फिर यहाँ आकर बटन दबाएँ और कॉल पर लौट जाएँ। " +
                    "$LENGTH सेकंड तक दोनों बोलते रहें।\n\nसामने वाले से पूछें कि आपकी आवाज़ पूरे समय आती रही या बीच में बंद हुई।")
                button("टेस्ट शुरू करें") { start() }
            }
        }
        if (!isRunning() && report.exists()) results()
    }

    private fun isRunning() = startedAt > 0 && !report.exists() && System.currentTimeMillis() - startedAt < (LENGTH + 25) * 1000L

    private fun open(address: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) } catch (_: Exception) { }
    }

    // MARK: the test

    private val service = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val answer = try {
                IShell.Stub.asInterface(binder).start(applicationInfo.sourceDir, folder.path)
            } catch (error: Exception) { error.toString() }
            if (answer.isNotEmpty()) fail(answer)
            show()
        }

        override fun onServiceDisconnected(name: ComponentName) {}
    }

    private fun fail(what: String) {
        startedAt = 0
        problem = "टेस्ट शुरू नहीं हुआ: $what"
    }

    private fun start() {
        player?.release()
        player = null
        problem = null
        folder.mkdirs()
        folder.listFiles()?.forEach { it.delete() }
        startedAt = System.currentTimeMillis()
        val arguments = Shizuku.UserServiceArgs(ComponentName(this, ShellService::class.java))
            .daemon(false).processNameSuffix("sound").version(1)
        try { Shizuku.bindUserService(arguments, service) } catch (error: Exception) { fail(error.toString()) }
        show()
    }

    // MARK: the results

    private fun results() {
        val data = try { JSONObject(report.readText()) } catch (_: Exception) { return }
        text("नतीजा", 22f)
        val others = data.optJSONArray("others")
        val ways = listOf("सामने वाले की आवाज़, तरीका 1", "सामने वाले की आवाज़, तरीका 2", "सामने वाले की आवाज़, जब माइक भी चालू था")
        for (index in 0 until (others?.length() ?: 0)) line(ways[index], others!!.getJSONObject(index))
        val list = data.optJSONArray("microphones")
        val names = mapOf("mic" to "आपकी आवाज़, तरीका 1", "recognition" to "आपकी आवाज़, तरीका 2", "communication" to "आपकी आवाज़, तरीका 3")
        for (index in 0 until (list?.length() ?: 0)) {
            val item = list!!.getJSONObject(index)
            line(names[item.optString("name")] ?: item.optString("name"), item)
        }
        data.optString("problem").takeIf { it.isNotEmpty() }?.let { text("दिक्कत: $it", color = Color.rgb(230, 80, 70)) }
        button("रिपोर्ट कॉपी करें") {
            // Holds the phone's model, the numbers above and errors. No sound and nothing personal.
            val log = File(folder, "log.txt").takeIf { it.exists() }?.readText()?.takeLast(3000).orEmpty()
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("report", data.toString(1) + "\n" + log))
            Toast.makeText(this, "कॉपी हो गई", Toast.LENGTH_SHORT).show()
        }
        button("रिकॉर्डिंग मिटाएँ") {
            player?.release()
            player = null
            folder.listFiles()?.forEach { it.delete() }
            show()
        }
    }

    private fun line(name: String, item: JSONObject) {
        val wrong = item.optString("problem")
        val loud = item.optInt("loudest", 0)
        val heard = wrong.isEmpty() && loud >= 2
        text((if (heard) "✅ " else "❌ ") + name + "\n" + (if (wrong.isNotEmpty()) wrong else "सबसे तेज़: $loud%"),
            color = if (heard) Color.rgb(70, 170, 100) else Color.rgb(230, 80, 70))
        val file = File(folder, item.optString("file"))
        if (item.has("file") && file.exists()) button("▶ सुनें") { play(file) }
    }

    private fun play(file: File) {
        player?.release()
        try {
            player = MediaPlayer().apply {
                setDataSource(file.path)
                prepare()
                start()
            }
        } catch (error: Exception) {
            Toast.makeText(this, error.toString(), Toast.LENGTH_LONG).show()
        }
    }

    private companion object { const val LENGTH = 48 }
}
