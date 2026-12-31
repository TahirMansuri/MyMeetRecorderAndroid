package io.github.tahirmansuri.meetrecorder

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class Recording(val uri: Uri, val name: String, val bytes: Long, val millis: Long, val added: Long)

/** The user's choices. */
class Choices(context: Context) {
    private val store = context.getSharedPreferences("choices", Context.MODE_PRIVATE)

    var clear by State("size", store.getInt("size", 0)) { store.edit().putInt("size", it).apply() }
    var voice by State("voice", if (store.getInt("microphone", 0) == 3) 0 else store.getInt("voice", 1)) { store.edit().putInt("voice", it).apply() }
    var mode by State("mode", store.getInt("microphone", 0).takeIf { it in 0..2 } ?: 0) { store.edit().putInt("microphone", it).apply() }

    private class State(name: String, start: Int, private val save: (Int) -> Unit) {
        private var value by mutableStateOf(start)
        operator fun getValue(owner: Any?, property: kotlin.reflect.KProperty<*>) = value
        operator fun setValue(owner: Any?, property: kotlin.reflect.KProperty<*>, new: Int) {
            value = new
            save(new)
        }
    }
}

/** Does what the buttons ask for. The pages themselves are in Pages.kt. */
class MainActivity : ComponentActivity() {
    lateinit var choices: Choices
        private set
    var recordings by mutableStateOf(listOf<Recording>())
        private set
    private var renaming: Pair<Uri, String>? = null

    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            RecordService.start(this, result.resultCode, data, choices.clear == 0, if (choices.voice == 0) -1 else choices.mode)
        }
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    /** Android asks the user itself about recordings that an earlier installation of the app made. */
    private val approval = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val pending = renaming
        renaming = null
        if (result.resultCode == Activity.RESULT_OK && pending != null) write(pending.first, pending.second)
        load()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        choices = Choices(this)
        enableEdgeToEdge()
        setContent { App(this) }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        // A recording that was cut off may have left Developer options on.
        if (Now.phase == Now.Phase.IDLE) Switches.restore(this)
        load()
    }

    fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    fun open(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) { say("This page did not open on this phone") }
    }

    fun record() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        // The whole screen, so that the meeting stays in the picture when one switches apps.
        consent.launch(if (Build.VERSION.SDK_INT >= 34) manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else manager.createScreenCaptureIntent())
    }

    // MARK: setup

    fun isPaired() = getSharedPreferences("pairing", MODE_PRIVATE).getBoolean("done", false)
    fun forgetPairing() { getSharedPreferences("pairing", MODE_PRIVATE).edit().clear().commit() }
    fun openAbout() = open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
    fun openDeveloper() = open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
    fun pair() {
        PairService.start(this)
        if (!isPaired()) openDeveloper()
    }

    fun copyReport() {
        // The phone's model, how loud each side was, and errors. No sound and nothing personal.
        val report = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, app ${BuildConfig.VERSION_NAME}\n" +
            "other ${Now.otherBest}%, voice ${Now.voiceBest}%\n${Now.message}\n" + synchronized(Now.notes) { Now.notes.joinToString("\n") }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("report", report))
        say("Report copied")
    }

    // MARK: recordings

    fun load() {
        val columns = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION, MediaStore.Video.Media.DATE_ADDED)
        val list = mutableListOf<Recording>()
        try {
            contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, columns, "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?",
                arrayOf("Movies/MeetRecorder%"), "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use {
                while (it.moveToNext()) {
                    list += Recording(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, it.getLong(0)),
                        it.getString(1).removeSuffix(".mp4"), it.getLong(2), it.getLong(3), it.getLong(4) * 1000)
                }
            }
        } catch (_: Exception) { }
        recordings = list
    }

    fun play(uri: Uri) = open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))

    fun share(uri: Uri) = open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }, "Share recording"))

    fun delete(uri: Uri) {
        try {
            contentResolver.delete(uri, null, null)
        } catch (_: SecurityException) {
            approval.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(contentResolver, listOf(uri)).intentSender).build())
        }
        load()
    }

    fun rename(uri: Uri, name: String) {
        val clean = name.trim().replace(Regex("[\\\\/:*?\"<>|\\n]"), " ").take(100)
        if (clean.isEmpty()) return
        try {
            write(uri, clean)
        } catch (_: SecurityException) {
            renaming = uri to clean
            approval.launch(IntentSenderRequest.Builder(MediaStore.createWriteRequest(contentResolver, listOf(uri)).intentSender).build())
        }
        load()
    }

    private fun write(uri: Uri, name: String) {
        try {
            contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4") }, null, null)
        } catch (error: SecurityException) {
            throw error
        } catch (_: Exception) {
            say("The name was not changed. A file with this name may already exist.")
        }
    }
}
