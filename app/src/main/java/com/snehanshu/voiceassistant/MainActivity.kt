package com.snehanshu.voiceassistant

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings as GearIcon
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val Blue = Color(0xFF0A55F5)
private val Ink = Color(0xFF14213D)
private val Pale = Color(0xFFF2F6FF)
private val Night = listOf(Color(0xFF070B2A), Color(0xFF152A6B), Color(0xFF081633))

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var voices by mutableStateOf<List<Voice>>(emptyList())
    private var ttsReady by mutableStateOf(false)
    private var resumeTick by mutableStateOf(0)
    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("assistant_prefs", MODE_PRIVATE)
        tts = TextToSpeech(this, this)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Pale)) { App() }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        voices = tts?.voices.orEmpty()
            .filter { it.locale.language == "hi" && !it.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
            .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })
        ttsReady = true
    }

    // Saved choice first, then a best guess by voice name (names do not always state gender).
    private fun voiceFor(gender: String): Voice? {
        val saved = prefs.getString("voice_$gender", null)
        voices.firstOrNull { it.name == saved }?.let { return it }
        val hints = if (gender == "Girl") listOf("female", "-hia-", "-hic-") else listOf("#male", "_male", "-hid-", "-hie-")
        return hints.firstNotNullOfOrNull { h -> voices.firstOrNull { it.name.lowercase(Locale.ROOT).contains(h) } }
    }

    private fun speak(text: String, gender: String) {
        val engine = tts ?: return
        if (!ttsReady) return
        engine.language = Locale("hi", "IN")
        val voice = voiceFor(gender)
        if (voice != null) engine.voice = voice
        // Pitch helps tell the two apart when no matching voice is found.
        engine.setPitch(if (voice != null) 1f else if (gender == "Girl") 1.3f else 0.75f)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    private fun granted(p: String) = Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun greeting(gender: String, call: String, flirt: Boolean, emotions: Boolean): String {
        val ready = if (gender == "Girl") "तैयार हूँ" else "रेडी हूँ"
        return when {
            !emotions -> "नमस्ते $call. मैं आपकी मदद के लिए $ready."
            flirt -> "हेलो $call! आपकी आवाज़ का ही इंतज़ार था. बोलिए, क्या करूँ आपके लिए?"
            else -> "अरे वाह $call! आप आ गए, मैं बिल्कुल $ready!"
        }
    }

    @Composable
    private fun App() {
        var userName by remember { mutableStateOf(prefs.getString("user_name", "").orEmpty()) }
        var botName by remember { mutableStateOf(prefs.getString("bot_name", "Maya").orEmpty()) }
        var gender by remember { mutableStateOf(prefs.getString("gender", "Boy").orEmpty()) }
        var flirt by remember { mutableStateOf(prefs.getBoolean("flirt", true)) }
        var emotions by remember { mutableStateOf(prefs.getBoolean("emotions", true)) }
        var screen by remember { mutableStateOf(if (userName.isBlank()) "start" else "home") }
        val defaultNick = if (gender == "Girl") "Jaanu" else "Bhai"
        var nick by remember(gender) { mutableStateOf(prefs.getString("nick_$gender", defaultNick).orEmpty()) }
        val call = "$nick $userName".trim()
        fun pick(g: String) { gender = g; prefs.edit().putString("gender", g).apply() }

        BackHandler(screen == "settings" || screen == "permissions") { screen = "home" }

        // First launch: ask the name aloud.
        LaunchedEffect(ttsReady, gender) {
            if (ttsReady && screen == "start") speak("नमस्ते! आपका नाम क्या है? मैं आपको किस नाम से बुलाऊँ?", gender)
        }

        when (screen) {
            "start" -> Page(Modifier.background(Pale)) {
                Spacer(Modifier.height(32.dp))
                Text("What should I call you?", fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, color = Ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(userName, { userName = it }, label = { Text("Enter your name") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(botName, { botName = it }, label = { Text("Assistant ka naam") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                Text("Choose your voice", fontWeight = FontWeight.Bold, color = Ink)
                GenderPicker(gender, ::pick)
                BigButton("Continue", userName.isNotBlank() && botName.isNotBlank()) {
                    userName = userName.trim()
                    prefs.edit().putString("user_name", userName).putString("bot_name", botName.trim()).apply()
                    screen = "home"
                    speak(greeting(gender, "$nick $userName".trim(), flirt, emotions), gender)
                }
            }
            "home" -> Page(Modifier.background(Brush.verticalGradient(Night))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ screen = "settings" }) { Icon(Icons.Default.GearIcon, "Settings", tint = Color.White) }
                    Spacer(Modifier.weight(1f))
                    TextButton({ screen = "permissions" }) { Text("Permissions", color = Color(0xFF9FD8FF)) }
                }
                Text("Hello, $call", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Orb(Modifier.align(Alignment.CenterHorizontally).clickable {
                    if (granted(Manifest.permission.RECORD_AUDIO)) speak(greeting(gender, call, flirt, emotions), gender)
                    else {
                        speak(if (emotions) "हम्फ़! पहले आप माइक की परमिशन दो!" else "पहले माइक की परमिशन दीजिए.", gender)
                        screen = "permissions"
                    }
                })
                Text("${botName.trim()} ko sunne ke liye orb tap karein", color = Color(0xFFB9D4FF), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            "settings" -> Page(Modifier.background(Pale)) {
                Header("Voice & Personality") { screen = "home" }
                Section("Voice & Persona") {
                    GenderPicker(gender, ::pick)
                    VoiceList(gender, call)
                }
                Section("Mood") {
                    Toggle("Emotion Reactions", "Happy aur narazgi wale jawab", emotions) { emotions = it; prefs.edit().putBoolean("emotions", it).apply() }
                    Toggle("Flirt Mode", "OFF = normal dost jaisa", flirt && emotions) { flirt = it; prefs.edit().putBoolean("flirt", it).apply() }
                }
                Section("Names") { Names(nick, defaultNick) { nick = it; prefs.edit().putString("nick_$gender", it).apply() } }
                Section("Advanced TTS (optional)") { OnnxPicker() }
                BigButton("Permissions", true) { screen = "permissions" }
            }
            else -> Page(Modifier.background(Pale)) {
                Header("Permissions") { screen = "home" }
                Permissions()
            }
        }
    }

    @Composable
    private fun Page(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
        Column(modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }

    @Composable
    private fun Header(title: String, back: () -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.Default.ArrowBack, "Back", tint = Ink) }
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        }
    }

    @Composable
    private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, fontWeight = FontWeight.Bold, color = Ink)
                content()
            }
        }
    }

    @Composable
    private fun BigButton(text: String, enabled: Boolean, onClick: () -> Unit) {
        Button(onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text(text, fontSize = 17.sp) }
    }

    @Composable
    private fun GenderPicker(selected: String, pick: (String) -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Girl", "Boy").forEach { g ->
                val on = g == selected
                Button({ pick(g) }, colors = ButtonDefaults.buttonColors(containerColor = if (on) Blue else Color(0xFFDDE7FB), contentColor = if (on) Color.White else Ink), shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f).height(52.dp)) {
                    Text(if (g == "Girl") "Girl \u2640" else "Boy \u2642")
                }
            }
        }
    }

    @Composable
    private fun VoiceList(gender: String, call: String) {
        var chosen by remember(gender, voices) { mutableStateOf(voiceFor(gender)?.name) }
        Text(if (voices.isEmpty()) "Offline Hindi voice nahi mili. Phone ki Text-to-speech settings se Hindi voice data install karein."
            else "Har voice tap karke suniye. Jo sabse natural lage, wahi save ho jayegi.", fontSize = 13.sp, color = Color.Gray)
        voices.forEachIndexed { i, v ->
            Row(Modifier.fillMaxWidth().clickable {
                chosen = v.name
                prefs.edit().putString("voice_$gender", v.name).apply()
                speak("नमस्ते $call, मेरी आवाज़ कैसी लगी?", gender)
            }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = chosen == v.name, onClick = null)
                Spacer(Modifier.width(10.dp))
                Text("Voice ${i + 1}  (${v.name})", fontSize = 13.sp, color = Ink, modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }

    @Composable
    private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Ink, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Color.Gray, fontSize = 12.sp)
            }
            Switch(checked, onChange)
        }
    }

    @Composable
    private fun Names(current: String, fallback: String, select: (String) -> Unit) {
        var list by remember { mutableStateOf(prefs.getStringSet("names", setOf("Jaanu", "Bhai", "Behan")).orEmpty().toSet()) }
        var new by remember { mutableStateOf("") }
        fun save(s: Set<String>) { list = s; prefs.edit().putStringSet("names", s).apply() }
        list.sorted().forEach { n ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = n == current, onClick = { select(n) })
                Text(n, color = Ink, modifier = Modifier.weight(1f))
                TextButton({ new = n; save(list - n) }) { Text("Edit") }
                TextButton({ save(list - n); if (n == current) select("") }) { Text("Delete") }
            }
        }
        OutlinedTextField(new, { new = it }, label = { Text("Naya nickname (default: $fallback)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button({ val n = new.trim(); save(list + n); select(n); new = "" }, enabled = new.isNotBlank()) { Text("Add name") }
    }

    @Composable
    private fun OnnxPicker() {
        var model by remember { mutableStateOf<Uri?>(null) }
        var config by remember { mutableStateOf<Uri?>(null) }
        val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model = it }
        val pickConfig = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) config = it }
        Text("Advanced playback abhi enabled nahi hai; Phone TTS hi chalega.", fontSize = 12.sp, color = Color.Gray)
        OutlinedButton({ pickModel.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text(if (model == null) "Choose ONNX model" else "Model selected") }
        OutlinedButton({ pickConfig.launch(arrayOf("application/json", "*/*")) }, modifier = Modifier.fillMaxWidth()) { Text(if (config == null) "Choose JSON file" else "JSON selected") }
    }

    @Composable
    private fun Permissions() {
        var answered by remember { mutableStateOf(0) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answered++ }
        val appUri = Uri.parse("package:$packageName")
        val tick = resumeTick + answered
        val overlay = remember(tick) { Settings.canDrawOverlays(this) }
        val battery = remember(tick) { (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName) }

        @Composable
        fun Runtime(title: String, subtitle: String, perms: Array<String>) {
            val on = remember(tick) { perms.all { granted(it) } }
            Section(title) {
                Toggle(if (on) "Allowed" else "Not allowed", subtitle, on) {
                    if (!on && !prefs.getBoolean("asked_$title", false)) {
                        prefs.edit().putBoolean("asked_$title", true).apply()
                        ask.launch(perms)
                    } else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
                }
            }
        }

        Runtime("Microphone", "Zaroori: voice input", arrayOf(Manifest.permission.RECORD_AUDIO))
        Section("Display Over Other Apps") {
            Toggle(if (overlay) "Allowed" else "Not allowed", "Floating orb ke liye", overlay) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri)) }
        }
        Runtime("Contacts", "Naam se contact dhoondhna", arrayOf(Manifest.permission.READ_CONTACTS))
        val phone = mutableListOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 26) phone.add(Manifest.permission.ANSWER_PHONE_CALLS)
        Runtime("Calls", "Call lagana aur uthana", phone.toTypedArray())
        Runtime("SMS (optional)", "Message padhna aur bhejna", arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS))
        Section("Battery Optimization Exemption") {
            Toggle(if (battery) "Allowed" else "Not allowed", "Background me band na ho", battery) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    @Composable
    private fun Orb(modifier: Modifier) {
        val anim = rememberInfiniteTransition(label = "orb")
        val angle by anim.animateFloat(0f, 360f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "spin")
        val pulse by anim.animateFloat(0.92f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "pulse")
        Canvas(modifier.size(280.dp)) {
            val r = size.minDimension / 2
            drawCircle(Color(0x223F8CFF), r * pulse)
            drawCircle(Color(0x333F8CFF), r * 0.84f * pulse)
            rotate(angle) {
                drawCircle(Brush.sweepGradient(listOf(Color(0xFF29E0FF), Blue, Color(0xFF9B4DFF), Color(0xFF29E0FF))), r * 0.68f * pulse)
            }
            drawCircle(Brush.radialGradient(listOf(Color(0xCCFFFFFF), Color.Transparent), radius = r * 0.55f), r * 0.55f)
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
