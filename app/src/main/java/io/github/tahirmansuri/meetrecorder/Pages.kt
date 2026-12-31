package io.github.tahirmansuri.meetrecorder

import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

// MARK: colours

private val Red = Color(0xFFE5383F)
private val Amber = Color(0xFFFFB74D)
private val Teal = Color(0xFF3DB8AC)
private val light = lightColorScheme(primary = Color(0xFF4A3F95), onPrimary = Color.White, primaryContainer = Color(0xFFE4DFFF),
    onPrimaryContainer = Color(0xFF1B1149), secondaryContainer = Color(0xFFE4DFFF), onSecondaryContainer = Color(0xFF1B1149),
    background = Color(0xFFF7F5FC), onBackground = Color(0xFF1C1A26), surface = Color.White, onSurface = Color(0xFF1C1A26),
    surfaceVariant = Color(0xFFECE9F5), onSurfaceVariant = Color(0xFF5B5769), outline = Color(0xFF8A8599), outlineVariant = Color(0xFFD9D5E6))
private val dark = darkColorScheme(primary = Color(0xFFC5BDFF), onPrimary = Color(0xFF2A1F68), primaryContainer = Color(0xFF41367F),
    onPrimaryContainer = Color(0xFFE6E0FF), secondaryContainer = Color(0xFF41367F), onSecondaryContainer = Color(0xFFE6E0FF),
    background = Color(0xFF13111B), onBackground = Color(0xFFE9E6F2), surface = Color(0xFF1F1C2A), onSurface = Color(0xFFE9E6F2),
    surfaceVariant = Color(0xFF2C2939), onSurfaceVariant = Color(0xFFB7B2C6), outline = Color(0xFF8D889C), outlineVariant = Color(0xFF3A3648))

/** What the pages show, read twice a second. */
private data class View(val phase: Now.Phase, val message: String?, val pairing: String, val allowed: Boolean, val optionsOn: Boolean,
    val seconds: Long, val other: Int, val voice: Int, val hasReport: Boolean, val paired: Boolean)

private fun look(activity: MainActivity) = View(Now.phase, Now.message, PairService.state, Switches.allowed(activity), Switches.areOn(activity),
    if (Now.phase == Now.Phase.RECORDING) (System.currentTimeMillis() - Now.startedAt) / 1000 else 0, Now.other, Now.voice,
    Now.notes.isNotEmpty(), activity.isPaired())

@Composable
fun App(activity: MainActivity) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light) {
        val view by produceState(look(activity)) {
            while (true) {
                value = look(activity)
                delay(500)
            }
        }
        var settings by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(view.phase) { if (view.phase == Now.Phase.IDLE) activity.load() }
        BackHandler(enabled = settings) { settings = false }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                view.phase != Now.Phase.IDLE -> Running(activity, view)
                !view.allowed -> Setup(activity, view)
                settings -> SettingsPage(activity, view) { settings = false }
                else -> Home(activity, view) { settings = true }
            }
        }
    }
}

// MARK: pieces

@Composable
private fun Card(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surface, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = color) {
        Column(Modifier.padding(18.dp), content = content)
    }
}

@Composable
private fun Title(text: String) = Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Small(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier, color = color, fontSize = 14.sp, lineHeight = 20.sp)

@Composable
private fun Banner(icon: ImageVector, tint: Color, text: String, content: @Composable () -> Unit = {}) {
    Card(color = tint.copy(alpha = 0.14f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint)
            Text(text, Modifier.padding(start = 12.dp).weight(1f), fontSize = 15.sp, lineHeight = 21.sp)
        }
        content()
    }
}

@Composable
private fun Header(title: String, back: (() -> Unit)? = null, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        end()
    }
}

private fun time(seconds: Long): String {
    val hours = seconds / 3600
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
}

// MARK: home

@Composable
private fun Home(activity: MainActivity, view: View, openSettings: () -> Unit) {
    val choices = activity.choices
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Header("Meet Recorder") { IconButton(openSettings) { Icon(Icons.Filled.Settings, "Settings") } } }
        view.message?.let { message ->
            item {
                val good = message.contains("both voices")
                Banner(if (good) Icons.Filled.CheckCircle else Icons.Filled.Warning, if (good) Teal else Red, message) {
                    if (Now.saved != null) TextButton({ Now.saved?.let(activity::play) }) { Text("Play") }
                }
            }
        }
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = activity::record).padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(124.dp).background(Red.copy(alpha = 0.16f), CircleShape), Alignment.Center) {
                            Box(Modifier.size(94.dp).background(Red, CircleShape), Alignment.Center) {
                                Box(Modifier.size(34.dp).background(Color.White, CircleShape))
                            }
                        }
                        Text("Start recording", Modifier.padding(top = 14.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Small("Let everyone in the meeting know you are recording", Modifier.padding(top = 4.dp))
                }
            }
        }
        item {
            Card {
                Row(Modifier.fillMaxWidth().toggleable(choices.voice == 1, role = Role.Switch) { choices.voice = if (it) 1 else 0 },
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.mic), null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                        Title("Record my voice too")
                        Small(if (choices.voice == 1) "Records you and the other person" else "Records only the other person")
                    }
                    Switch(choices.voice == 1, null)
                }
                Spacer(Modifier.height(18.dp))
                Title("Video quality")
                Quality(choices, Modifier.padding(top = 10.dp))
            }
        }
        if (view.optionsOn) item {
            Banner(Icons.Filled.Warning, Amber, "Developer options are on. Some banking apps may refuse to open.") {
                TextButton({ Switches.turnOff(activity) }) { Text("Turn off now") }
            }
        }
        item { Text("Recordings", Modifier.padding(top = 10.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold) }
        if (activity.recordings.isEmpty()) item { Card { Small("No recordings yet. They will appear here and in the MeetRecorder folder of your gallery.") } }
        items(activity.recordings, key = { it.uri.toString() }) { RecordingRow(activity, it) }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun Quality(choices: Choices, modifier: Modifier = Modifier) {
    Column(modifier) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Small file", "Clear video").forEachIndexed { index, name ->
                SegmentedButton(choices.clear == index, { choices.clear = index }, SegmentedButtonDefaults.itemShape(index, 2)) { Text(name) }
            }
        }
        // 450 or 900 kbit/s of picture and 64 of sound, for one hour.
        Small(if (choices.clear == 0) "720p • up to about 230 MB per hour" else "1080p • up to about 430 MB per hour", Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun RecordingRow(activity: MainActivity, item: Recording) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val picture by produceState<ImageBitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) {
            try { context.contentResolver.loadThumbnail(item.uri, Size(240, 240), null).asImageBitmap() } catch (_: Exception) { null }
        }
    }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.clickable { activity.play(item.uri) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
                picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                Box(Modifier.size(28.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = Color.White)
                }
            }
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(item.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val day = DateUtils.formatDateTime(context, item.added, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)
                Small("${time(item.millis / 1000)} • ${Formatter.formatShortFileSize(context, item.bytes)} • $day", Modifier.padding(top = 2.dp))
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More options") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Play") }, { menu = false; activity.play(item.uri) })
                    DropdownMenuItem({ Text("Share") }, { menu = false; activity.share(item.uri) })
                    DropdownMenuItem({ Text("Rename") }, { menu = false; renaming = true })
                    DropdownMenuItem({ Text("Delete", color = Red) }, { menu = false; deleting = true })
                }
            }
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(item.name) }
        AlertDialog({ renaming = false }, { TextButton({ renaming = false; activity.rename(item.uri, name) }) { Text("Save") } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancel") } }, title = { Text("Rename") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) })
    }
    if (deleting) AlertDialog({ deleting = false }, { TextButton({ deleting = false; activity.delete(item.uri) }) { Text("Delete", color = Red) } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } }, title = { Text("Delete recording?") },
        text = { Text("\"${item.name}\" will be deleted permanently.") })
}

// MARK: while recording

@Composable
private fun Running(activity: MainActivity, view: View) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (view.phase) {
            Now.Phase.RECORDING -> {
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(if (view.seconds % 2 == 0L) Red else Red.copy(alpha = 0.3f), CircleShape))
                    Text("Recording in progress", Modifier.padding(start = 10.dp), color = Red, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(time(view.seconds), Modifier.padding(vertical = 8.dp), fontSize = 60.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.height(20.dp))
                Card {
                    Meter(rememberVectorPainter(Icons.Filled.Person), "Other person", view.other, Amber)
                    if (activity.choices.voice == 1) {
                        Spacer(Modifier.height(18.dp))
                        Meter(painterResource(R.drawable.mic), "You", view.voice, Teal)
                    }
                }
                Small("Go to your meeting now. Recording continues in the background. You can also stop it from the notification.", Modifier.padding(top = 16.dp))
                Spacer(Modifier.weight(1f))
            }
            else -> {
                Spacer(Modifier.weight(1f))
                CircularProgressIndicator()
                Text(if (view.phase == Now.Phase.SAVING) "Saving…" else "Getting ready…", Modifier.padding(top = 20.dp), fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold)
                if (view.phase == Now.Phase.CONNECTING) Small("This can take up to 30 seconds. If the phone asks \"Allow USB debugging?\", tick \"Always allow\" and tap Allow.",
                    Modifier.padding(top = 10.dp))
                Spacer(Modifier.weight(1f))
            }
        }
        if (view.phase != Now.Phase.SAVING) Button({ RecordService.stop(activity) }, Modifier.fillMaxWidth().height(60.dp),
            shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)) {
            Box(Modifier.size(16.dp).background(Color.White, RoundedCornerShape(3.dp)))
            Text(if (view.phase == Now.Phase.RECORDING) "Stop and save" else "Cancel", Modifier.padding(start = 12.dp), fontSize = 18.sp)
        }
    }
}

@Composable
private fun Meter(icon: Painter, name: String, level: Int, color: Color) {
    // Speech is mostly in the lower part of the scale; the root spreads it out.
    val part = kotlin.math.sqrt(level.coerceIn(0, 100) / 100f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Text(name, Modifier.padding(start = 10.dp).width(108.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(color, CircleShape))
        }
    }
}

// MARK: settings

private val microphones = listOf(
    Triple("Standard microphone", "Right for most phones. Keep this one if everything works.", "Recommended"),
    Triple("Voice typing microphone", "Choose this if the other person stops hearing you while you record.", null),
    Triple("Call microphone", "Choose this if the other person's voice echoes or is heard twice on speaker.", null))

@Composable
private fun SettingsPage(activity: MainActivity, view: View, back: () -> Unit) {
    val choices = activity.choices
    var asking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("Settings", back)
        Card {
            Title("Microphone mode")
            Small("How the app picks up your voice. Change it only if you have one of the problems below.", Modifier.padding(top = 4.dp, bottom = 8.dp))
            microphones.forEachIndexed { index, (name, use, badge) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).selectable(choices.mode == index, role = Role.RadioButton) { choices.mode = index }
                    .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(choices.mode == index, null)
                    Column(Modifier.padding(start = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, fontWeight = FontWeight.Medium)
                            if (badge != null) Surface(Modifier.padding(start = 8.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                Text(badge, Modifier.padding(horizontal = 8.dp, vertical = 1.dp), fontSize = 12.sp)
                            }
                        }
                        Small(use)
                    }
                }
            }
            Small("If the chosen mode gives no sound at all, the app tries the next one by itself.", Modifier.padding(top = 8.dp))
        }
        Card {
            Title("Video quality")
            Quality(choices, Modifier.padding(top = 10.dp))
        }
        Card {
            Title("Banking apps")
            Small(if (view.optionsOn) "Developer options are on right now, so some banking apps may refuse to open."
                else "Developer options are off. The app turns them on only while recording. Do not open banking apps during that time.", Modifier.padding(top = 4.dp))
            if (view.optionsOn) Button({ Switches.turnOff(activity) }, Modifier.padding(top = 10.dp)) { Text("Turn off Developer options") }
        }
        Card {
            Title("After restarting the phone")
            Small("Stay on Wi-Fi for the first recording. After that, mobile data works too. Before you travel, make a 5-second recording at home.", Modifier.padding(top = 4.dp))
        }
        Card {
            Title("Help")
            Small("If something goes wrong, copy the report and send it. It has the phone model and error details, but no sound.", Modifier.padding(top = 4.dp))
            OutlinedButton(activity::copyReport, Modifier.padding(top = 10.dp), enabled = view.hasReport) { Text("Copy report") }
            TextButton({ asking = true }) { Text("Set up the connection again") }
        }
        Small("Meet Recorder ${BuildConfig.VERSION_NAME} • Tahir Mansuri", Modifier.padding(vertical = 10.dp))
    }
    if (asking) AlertDialog({ asking = false }, {
        TextButton({
            asking = false
            activity.forgetPairing()
            activity.pair()
        }) { Text("Start") }
    }, dismissButton = { TextButton({ asking = false }) { Text("Cancel") } }, title = { Text("Set up again?") },
        text = { Text("Do this only if recording does not start. You need Wi-Fi, and you will enter a new 6-digit code from Wireless debugging.") })
}

// MARK: setup

@Composable
private fun Step(number: Int, title: String, text: String, content: @Composable () -> Unit = {}) {
    Card {
        Row {
            Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) {
                Text("$number", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.padding(start = 14.dp)) {
                Title(title)
                Small(text, Modifier.padding(top = 4.dp))
                content()
            }
        }
    }
}

@Composable
private fun Setup(activity: MainActivity, view: View) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("Meet Recorder")
        Banner(Icons.Filled.Info, MaterialTheme.colorScheme.primary, "One-time setup. It lets the app record the other person's voice in calls. " +
            "Developer options turn off by themselves when it is done.")
        if (view.pairing.startsWith("FAILED")) Banner(Icons.Filled.Warning, Red, view.pairing.removePrefix("FAILED: "))
        if (view.paired) {
            Step(1, "Keep Wireless debugging on", "The phone must be on Wi-Fi. Pairing is done, so no new code is needed.") {
                OutlinedButton(activity::openDeveloper, Modifier.padding(top = 10.dp)) { Text("Open Developer options") }
            }
            Step(2, "Finish connecting", "If the phone asks \"Allow USB debugging?\", tick \"Always allow\" and tap Allow.") {
                Button(activity::pair, Modifier.padding(top = 10.dp)) { Text("Finish connecting") }
            }
            TextButton(activity::forgetPairing) { Text("Pair again from the start") }
        } else {
            Step(1, "Connect to Wi-Fi", "The phone must be on Wi-Fi during setup.")
            Step(2, "Open Developer options", "In About phone, open Device identifiers and tap Build number 7 times.") {
                OutlinedButton(activity::openAbout, Modifier.padding(top = 10.dp)) { Text("Open About phone") }
            }
            Step(3, "Connect with Wireless debugging", "Tap the button. On the page that opens, turn on Wireless debugging, tap its name, and open " +
                "\"Pair device with pairing code\".") {
                Button(activity::pair, Modifier.padding(top = 10.dp)) { Text("Start connecting") }
            }
            Step(4, "Enter code", "Keep the page with the code open. Pull down the notifications, tap \"Enter code\" and type the 6 digits.")
        }
        if (view.hasReport) TextButton(activity::copyReport) { Text("Copy report") }
        Spacer(Modifier.height(12.dp))
    }
}
