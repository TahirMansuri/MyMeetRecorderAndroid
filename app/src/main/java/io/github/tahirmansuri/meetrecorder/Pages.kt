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
        if (back != null) IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "वापस") }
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
        item { Header("Meet Recorder") { IconButton(openSettings) { Icon(Icons.Filled.Settings, "सेटिंग्स") } } }
        view.message?.let { message ->
            item {
                val good = message.contains("दोनों की")
                Banner(if (good) Icons.Filled.CheckCircle else Icons.Filled.Warning, if (good) Teal else Red, message) {
                    if (Now.saved != null) TextButton({ Now.saved?.let(activity::play) }) { Text("देखें") }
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
                        Text("रिकॉर्डिंग शुरू करें", Modifier.padding(top = 14.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Small("मीटिंग में सबको बता दें कि आप रिकॉर्ड कर रहे हैं", Modifier.padding(top = 4.dp))
                }
            }
        }
        item {
            Card {
                Row(Modifier.fillMaxWidth().toggleable(choices.voice == 1, role = Role.Switch) { choices.voice = if (it) 1 else 0 },
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.mic), null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                        Title("मेरी आवाज़ भी रिकॉर्ड करें")
                        Small(if (choices.voice == 1) "आपकी और सामने वाले की, दोनों आवाज़ें आएँगी" else "सिर्फ़ सामने वाले की आवाज़ आएगी")
                    }
                    Switch(choices.voice == 1, null)
                }
                Spacer(Modifier.height(18.dp))
                Title("वीडियो क्वालिटी")
                Quality(choices, Modifier.padding(top = 10.dp))
            }
        }
        if (view.optionsOn) item {
            Banner(Icons.Filled.Warning, Amber, "Developer options ऑन हैं। इस वजह से बैंकिंग ऐप्स रुक सकते हैं।") {
                TextButton({ Switches.turnOff(activity) }) { Text("अभी बंद करें") }
            }
        }
        item { Text("रिकॉर्डिंग", Modifier.padding(top = 10.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold) }
        if (activity.recordings.isEmpty()) item { Card { Small("अभी कोई रिकॉर्डिंग नहीं है। वे यहाँ और गैलरी के MeetRecorder फ़ोल्डर में दिखेंगी।") } }
        items(activity.recordings, key = { it.uri.toString() }) { RecordingRow(activity, it) }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun Quality(choices: Choices, modifier: Modifier = Modifier) {
    Column(modifier) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("छोटी फ़ाइल", "साफ़ वीडियो").forEachIndexed { index, name ->
                SegmentedButton(choices.clear == index, { choices.clear = index }, SegmentedButtonDefaults.itemShape(index, 2)) { Text(name) }
            }
        }
        // 450 or 900 kbit/s of picture and 64 of sound, for one hour.
        Small(if (choices.clear == 0) "720p • 1 घंटे में करीब 230 MB तक" else "1080p • 1 घंटे में करीब 430 MB तक", Modifier.padding(top = 8.dp))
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
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "और विकल्प") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("देखें") }, { menu = false; activity.play(item.uri) })
                    DropdownMenuItem({ Text("शेयर करें") }, { menu = false; activity.share(item.uri) })
                    DropdownMenuItem({ Text("नाम बदलें") }, { menu = false; renaming = true })
                    DropdownMenuItem({ Text("मिटाएँ", color = Red) }, { menu = false; deleting = true })
                }
            }
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(item.name) }
        AlertDialog({ renaming = false }, { TextButton({ renaming = false; activity.rename(item.uri, name) }) { Text("सेव करें") } },
            dismissButton = { TextButton({ renaming = false }) { Text("रहने दें") } }, title = { Text("नाम बदलें") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) })
    }
    if (deleting) AlertDialog({ deleting = false }, { TextButton({ deleting = false; activity.delete(item.uri) }) { Text("मिटाएँ", color = Red) } },
        dismissButton = { TextButton({ deleting = false }) { Text("रहने दें") } }, title = { Text("रिकॉर्डिंग मिटाएँ?") },
        text = { Text("\"${item.name}\" हमेशा के लिए मिट जाएगी।") })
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
                    Text("रिकॉर्डिंग चल रही है", Modifier.padding(start = 10.dp), color = Red, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(time(view.seconds), Modifier.padding(vertical = 8.dp), fontSize = 60.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.height(20.dp))
                Card {
                    Meter(rememberVectorPainter(Icons.Filled.Person), "सामने वाला", view.other, Amber)
                    if (activity.choices.voice == 1) {
                        Spacer(Modifier.height(18.dp))
                        Meter(painterResource(R.drawable.mic), "आप", view.voice, Teal)
                    }
                }
                Small("अब मीटिंग पर जाएँ। रिकॉर्डिंग चलती रहेगी। नोटिफ़िकेशन से भी रोक सकते हैं।", Modifier.padding(top = 16.dp))
                Spacer(Modifier.weight(1f))
            }
            else -> {
                Spacer(Modifier.weight(1f))
                CircularProgressIndicator()
                Text(if (view.phase == Now.Phase.SAVING) "सेव हो रहा है…" else "तैयारी हो रही है…", Modifier.padding(top = 20.dp), fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold)
                if (view.phase == Now.Phase.CONNECTING) Small("30 सेकंड तक लग सकते हैं। \"Allow USB debugging?\" पूछे, तो \"Always allow\" पर टिक करके Allow दबाएँ।",
                    Modifier.padding(top = 10.dp))
                Spacer(Modifier.weight(1f))
            }
        }
        if (view.phase != Now.Phase.SAVING) Button({ RecordService.stop(activity) }, Modifier.fillMaxWidth().height(60.dp),
            shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)) {
            Box(Modifier.size(16.dp).background(Color.White, RoundedCornerShape(3.dp)))
            Text(if (view.phase == Now.Phase.RECORDING) "रोकें और सेव करें" else "रद्द करें", Modifier.padding(start = 12.dp), fontSize = 18.sp)
        }
    }
}

@Composable
private fun Meter(icon: Painter, name: String, level: Int, color: Color) {
    // Speech is mostly in the lower part of the scale; the root spreads it out.
    val part = kotlin.math.sqrt(level.coerceIn(0, 100) / 100f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Text(name, Modifier.padding(start = 10.dp).width(96.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(color, CircleShape))
        }
    }
}

// MARK: settings

private val microphones = listOf(
    Triple("सामान्य माइक", "ज़्यादातर फ़ोन के लिए यही सही है।", "सलाह"),
    Triple("बोलकर लिखने वाला माइक", "इसे चुनें, अगर रिकॉर्डिंग के दौरान सामने वाले को आपकी आवाज़ जाना बंद हो जाए।", null),
    Triple("कॉल वाला माइक", "इसे चुनें, अगर स्पीकर पर सामने वाले की आवाज़ गूँजे या दो बार आए।", null))

@Composable
private fun SettingsPage(activity: MainActivity, view: View, back: () -> Unit) {
    val choices = activity.choices
    var asking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("सेटिंग्स", back)
        Card {
            Title("माइक का मोड")
            Small("आपकी आवाज़ किस तरह पकड़ी जाए। सब ठीक चल रहा हो, तो इसे न बदलें।", Modifier.padding(top = 4.dp, bottom = 8.dp))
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
            Small("चुने हुए मोड में माइक बिल्कुल चुप मिले, तो ऐप खुद अगला मोड आज़माता है।", Modifier.padding(top = 8.dp))
        }
        Card {
            Title("वीडियो क्वालिटी")
            Quality(choices, Modifier.padding(top = 10.dp))
        }
        Card {
            Title("बैंकिंग ऐप्स")
            Small(if (view.optionsOn) "Developer options अभी ऑन हैं, इसलिए कुछ बैंकिंग ऐप्स रुक सकते हैं।"
                else "Developer options बंद हैं। ऐप उन्हें सिर्फ़ रिकॉर्डिंग के दौरान ऑन करता है। उस समय बैंकिंग ऐप्स न खोलें।", Modifier.padding(top = 4.dp))
            if (view.optionsOn) Button({ Switches.turnOff(activity) }, Modifier.padding(top = 10.dp)) { Text("Developer options बंद करें") }
        }
        Card {
            Title("फ़ोन रीस्टार्ट होने के बाद")
            Small("पहली रिकॉर्डिंग के समय Wi-Fi से जुड़े रहें। उसके बाद मोबाइल डेटा पर भी चलेगा। सफ़र से पहले घर पर 5 सेकंड की एक रिकॉर्डिंग कर लें।", Modifier.padding(top = 4.dp))
        }
        Card {
            Title("मदद")
            Small("कुछ गड़बड़ हो, तो रिपोर्ट कॉपी करके भेजें। उसमें फ़ोन का मॉडल और एरर होते हैं, कोई आवाज़ या निजी जानकारी नहीं।", Modifier.padding(top = 4.dp))
            OutlinedButton(activity::copyReport, Modifier.padding(top = 10.dp), enabled = view.hasReport) { Text("रिपोर्ट कॉपी करें") }
            TextButton({ asking = true }) { Text("फ़ोन से जुड़ाव दोबारा करें") }
        }
        Small("Meet Recorder ${BuildConfig.VERSION_NAME} • Tahir Mansuri", Modifier.padding(vertical = 10.dp))
    }
    if (asking) AlertDialog({ asking = false }, {
        TextButton({
            asking = false
            activity.forgetPairing()
            activity.pair()
        }) { Text("शुरू करें") }
    }, dismissButton = { TextButton({ asking = false }) { Text("रहने दें") } }, title = { Text("दोबारा जोड़ें?") },
        text = { Text("यह तभी करें जब रिकॉर्डिंग शुरू न हो रही हो। Wi-Fi चाहिए, और Wireless debugging से 6 अंकों का कोड फिर डालना होगा।") })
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
        Banner(Icons.Filled.Info, MaterialTheme.colorScheme.primary, "एक बार का सेटअप। इससे ऐप कॉल में सामने वाले की आवाज़ भी रिकॉर्ड कर पाएगा। " +
            "पूरा होते ही Developer options अपने आप बंद हो जाएँगे।")
        if (view.pairing.startsWith("FAILED")) Banner(Icons.Filled.Warning, Red, view.pairing.removePrefix("FAILED: "))
        if (view.paired) {
            Step(1, "Wireless debugging ऑन रखें", "फ़ोन Wi-Fi से जुड़ा हो। कोड दोबारा नहीं चाहिए, पेयरिंग हो चुकी है।") {
                OutlinedButton(activity::openDeveloper, Modifier.padding(top = 10.dp)) { Text("Developer options खोलें") }
            }
            Step(2, "जुड़ाव पूरा करें", "\"Allow USB debugging?\" पूछे, तो \"Always allow\" पर टिक करके Allow दबाएँ।") {
                Button(activity::pair, Modifier.padding(top = 10.dp)) { Text("जुड़ाव पूरा करें") }
            }
            TextButton(activity::forgetPairing) { Text("शुरू से पेयरिंग करें") }
        } else {
            Step(1, "Wi-Fi से जुड़ें", "सेटअप के दौरान फ़ोन किसी Wi-Fi से जुड़ा होना चाहिए।")
            Step(2, "Developer options खोलें", "About phone में Device identifiers खोलें और Build number पर 7 बार टैप करें।") {
                OutlinedButton(activity::openAbout, Modifier.padding(top = 10.dp)) { Text("About phone खोलें") }
            }
            Step(3, "Wireless debugging से जोड़ें", "बटन दबाएँ। खुलने वाले पेज में Wireless debugging ऑन करें, उसके नाम पर टैप करें और " +
                "\"Pair device with pairing code\" खोलें।") {
                Button(activity::pair, Modifier.padding(top = 10.dp)) { Text("जोड़ना शुरू करें") }
            }
            Step(4, "कोड डालें", "कोड वाला पेज खुला रखें। ऊपर से नोटिफ़िकेशन खींचें, \"कोड डालें\" दबाएँ और 6 अंक लिखें।")
        }
        if (view.hasReport) TextButton(activity::copyReport) { Text("रिपोर्ट कॉपी करें") }
        Spacer(Modifier.height(12.dp))
    }
}
