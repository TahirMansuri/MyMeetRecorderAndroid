package io.github.tahirmansuri.meetrecorder

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** One page: the setup the first time, then the record button and the recordings. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var page: LinearLayout
    private var shown = ""
    private var clock: TextView? = null
    private var otherBar: ProgressBar? = null
    private var voiceBar: ProgressBar? = null
    private val store by lazy { getSharedPreferences("choices", MODE_PRIVATE) }
    private val red = Color.rgb(230, 80, 70)
    private val green = Color.rgb(70, 170, 100)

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
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        // A recording that was cut off may have left Developer options on.
        if (Now.phase == Now.Phase.IDLE) Switches.restore(this)
        shown = ""
        refresh()
    }

    override fun onPause() {
        handler.removeCallbacksAndMessages(null)
        super.onPause()
    }

    /** Builds the page anew only when something other than the clock has changed. */
    private fun refresh() {
        val key = "${Switches.allowed(this)} ${Now.phase} ${Now.message} ${PairService.state} ${Switches.areOn(this)}"
        if (key != shown) {
            shown = key
            page.removeAllViews()
            text("Meet Recorder", 26f)
            when {
                Now.phase != Now.Phase.IDLE -> running()
                Switches.allowed(this) -> ready()
                else -> setup()
            }
        }
        if (Now.phase == Now.Phase.RECORDING) {
            val seconds = (System.currentTimeMillis() - Now.startedAt) / 1000
            clock?.text = String.format("%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
            otherBar?.progress = Now.other
            voiceBar?.progress = Now.voice
        }
        handler.postDelayed({ refresh() }, 400)
    }

    // MARK: pieces

    private fun text(value: String, size: Float = 16f, color: Int? = null) = TextView(this).apply {
        text = value
        textSize = size
        color?.let { setTextColor(it) }
        setPadding(0, 12, 0, 12)
        page.addView(this)
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 16f
        setOnClickListener { action() }
        page.addView(this, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun bar(name: String): ProgressBar {
        text(name)
        return ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            contentDescription = name
            page.addView(this, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun choice(name: String, key: String, start: Int, options: List<Pair<Int, String>>) {
        text(name)
        val group = RadioGroup(this)
        for ((value, label) in options) group.addView(RadioButton(this).apply {
            id = value + 100
            text = label
            textSize = 15f
        })
        group.check(store.getInt(key, start) + 100)
        group.setOnCheckedChangeListener { _, id -> store.edit().putInt(key, id - 100).apply() }
        page.addView(group)
    }

    private fun open(intent: Intent) {
        try { startActivity(intent) } catch (error: Exception) { Toast.makeText(this, error.toString(), Toast.LENGTH_LONG).show() }
    }

    // MARK: the three pages

    private fun setup() {
        text("एक बार का सेटअप", 20f)
        text("कॉल की आवाज़ Android आम ऐप्स को नहीं देता। यह सेटअप वह रास्ता खोलता है। इसके बाद Developer options बंद हो जाएँगे, और " +
            "ऐप उन्हें सिर्फ़ रिकॉर्डिंग के दौरान ऑन करेगा।")
        if (getSharedPreferences("pairing", MODE_PRIVATE).getBoolean("done", false)) {
            text("पेयरिंग हो चुकी है। अब सिर्फ़ यह करें: Wi-Fi और Wireless debugging ऑन रखें और बटन दबाएँ।", color = green)
            button("जुड़ाव पूरा करें") { PairService.start(this) }
            button("Wireless debugging खोलें") { open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            if (PairService.state.startsWith("FAILED")) text(PairService.state.removePrefix("FAILED: "), color = red)
            button("शुरू से पेयरिंग करें") {
                getSharedPreferences("pairing", MODE_PRIVATE).edit().clear().commit()
                refreshSoon()
            }
            report()
            return
        }
        text("1. फ़ोन को Wi-Fi से जोड़ें।")
        text("2. Build number पर 7 बार टैप करें, ताकि Developer options खुल जाएँ। (About phone → Device identifiers)")
        button("About phone खोलें") { open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
        text("3. नीचे का बटन दबाएँ। खुलने वाले पेज में Wireless debugging ऑन करें, उसी के नाम पर टैप करें और \"Pair device with pairing code\" खोलें।\n\n" +
            "4. वह पेज खुला रखें। ऊपर से नोटिफ़िकेशन खींचकर \"कोड डालें\" दबाएँ और 6 अंक लिखें।")
        button("जोड़ना शुरू करें") {
            PairService.start(this)
            open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }
        if (PairService.state.startsWith("FAILED")) text(PairService.state.removePrefix("FAILED: "), color = red)
        report()
    }

    private fun ready() {
        Now.message?.let { text(it, color = if (it.contains("दोनों की")) green else red) }
        Now.saved?.let { uri -> button("▶ रिकॉर्डिंग देखें") { play(uri) } }
        button("● रिकॉर्डिंग शुरू करें") { ask() }.apply { textSize = 20f }
        text("मीटिंग में सबको बता दें कि आप रिकॉर्ड कर रहे हैं।", 14f)
        choice("वीडियो", "size", 0, listOf(0 to "छोटी फ़ाइल (720p)", 1 to "साफ़ (1080p)"))
        choice("आपकी आवाज़", "microphone", 0, listOf(0 to "तरीका 1", 1 to "तरीका 2 (सामने वाले को आप सुनाई न दें, तो यह)",
            2 to "तरीका 3", 3 to "रिकॉर्ड न करें"))
        if (Switches.areOn(this)) {
            text("Developer options अभी ऑन हैं। बैंकिंग ऐप्स इस वजह से रुक सकते हैं।", 14f, red)
            button("Developer options बंद करें") {
                Switches.turnOff(this)
                refreshSoon()
            }
        } else {
            text("Developer options बंद हैं। ✓", 14f, green)
        }
        recordings()
        report()
    }

    private fun report() {
        if (Now.notes.isNotEmpty()) button("रिपोर्ट कॉपी करें") {
            // The phone's model, how loud each side was, and errors. No sound and nothing personal.
            val report = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, app 0.4\n" +
                "other ${Now.otherBest}%, voice ${Now.voiceBest}%\n${Now.message}\n" + synchronized(Now.notes) { Now.notes.joinToString("\n") }
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("report", report))
            Toast.makeText(this, "कॉपी हो गई", Toast.LENGTH_SHORT).show()
        }
    }

    private fun running() {
        when (Now.phase) {
            Now.Phase.CONNECTING -> text("जुड़ रहे हैं… (30 सेकंड तक)\n\n\"Allow USB debugging?\" पूछे, तो \"Always allow\" पर टिक करके Allow दबाएँ।", 18f)
            Now.Phase.SAVING -> text("सेव हो रहा है…", 18f)
            else -> {
                text("● रिकॉर्डिंग चल रही है", 18f, red)
                clock = text("00:00:00", 40f)
                otherBar = bar("सामने वाला")
                voiceBar = if (store.getInt("microphone", 0) != 3) bar("आप") else null
                text("अब मीटिंग पर जाएँ। रोकने के लिए यहाँ या नोटिफ़िकेशन में बटन दबाएँ।")
            }
        }
        if (Now.phase != Now.Phase.SAVING) button("■ रोकें और सेव करें") { RecordService.stop(this) }.apply { textSize = 20f }
    }

    private fun refreshSoon() {
        shown = ""
        handler.removeCallbacksAndMessages(null)
        refresh()
    }

    // MARK: recording

    private fun ask() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        // The whole screen, so that the meeting stays in the picture when one switches apps.
        val intent = if (Build.VERSION.SDK_INT >= 34) manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else manager.createScreenCaptureIntent()
        @Suppress("DEPRECATION") startActivityForResult(intent, 2)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == 2 && result == RESULT_OK && data != null) {
            val microphone = store.getInt("microphone", 0)
            RecordService.start(this, result, data, store.getInt("size", 0) == 0, if (microphone == 3) -1 else microphone)
        }
    }

    private fun play(uri: Uri) = open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))

    private fun recordings() {
        val columns = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE)
        val list = mutableListOf<Triple<Uri, String, Long>>()
        try {
            contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, columns, "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?",
                arrayOf("Movies/MeetRecorder%"), "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use {
                while (it.moveToNext() && list.size < 8) {
                    list += Triple(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, it.getLong(0)), it.getString(1), it.getLong(2))
                }
            }
        } catch (_: Exception) { }
        if (list.isEmpty()) return
        text("रिकॉर्डिंग (Movies/MeetRecorder में)", 18f)
        for ((uri, name, size) in list) button("${name.removeSuffix(".mp4")}  •  ${Formatter.formatShortFileSize(this, size)}") { play(uri) }
    }
}
