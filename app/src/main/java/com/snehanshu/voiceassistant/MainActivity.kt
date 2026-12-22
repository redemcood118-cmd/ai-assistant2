package com.snehanshu.voiceassistant

import android.Manifest
import android.content.ComponentName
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.concurrent.thread

private val Ink = Color(0xFF14213D)
private val Blue = Color(0xFF2F7BFF)

/** Premium Settings (opened from the menu button on the home screen). */
class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private lateinit var prefs: SharedPreferences
    private var tts: TextToSpeech? = null
    private var voices by mutableStateOf<List<Voice>>(emptyList())
    private var tick by mutableStateOf(0)
    private var page by mutableStateOf("hub")
    private var models by mutableStateOf<List<String>>(emptyList())
    private var note by mutableStateOf("")
    private var noteBad by mutableStateOf(false)
    private var busy by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("assistant_prefs", MODE_PRIVATE)
        tts = TextToSpeech(this, this)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Blue)) { Root() } }
    }

    override fun onResume() {
        super.onResume()
        tick++
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        voices = tts?.voices.orEmpty()
            .filter { it.locale.language == "hi" && !it.isNetworkConnectionRequired }
            .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })
    }

    private val gender get() = prefs.getString("gender", "Boy").orEmpty()
    private fun put(k: String, v: String) = prefs.edit().putString(k, v).apply()
    private fun flag(k: String, v: Boolean) = prefs.edit().putBoolean(k, v).apply()

    private fun preview(text: String) {
        val e = tts ?: return
        e.language = Locale("hi", "IN")
        voices.firstOrNull { it.name == prefs.getString("voice_$gender", null) }?.let { e.voice = it }
        e.speak(text, TextToSpeech.QUEUE_FLUSH, null, "prev")
    }

    private fun granted(p: String) = Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun accessibilityOn(): Boolean {
        val me = ComponentName(this, AssistantService::class.java)
        return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    @Composable
    private fun Root() {
        BackHandler(page != "hub") { page = "hub"; note = "" }
        when (page) {
            "hub" -> Screen("Settings", { finish() }) { Hub() }
            "personal" -> Screen("Personal", { page = "hub" }) { Personal() }
            "persona" -> Screen("Voice & Personality", { page = "hub" }) { Persona() }
            "model" -> Screen("AI model", { page = "hub"; note = "" }) { ModelPage() }
            else -> Screen("Permissions", { page = "hub" }) { Perms() }
        }
    }

    @Composable
    private fun Screen(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFEAF1FF), Color(0xFFD6E3FA)))).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.Default.ArrowBack, "Back", tint = Ink) }
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }

    @Composable
    private fun Group(label: String) = Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink.copy(alpha = 0.55f), modifier = Modifier.padding(start = 6.dp, top = 6.dp))

    @Composable
    private fun Tile(icon: ImageVector, color: Color) {
        Box(Modifier.size(46.dp).background(color, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White) }
    }

    @Composable
    private fun Card2(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
        Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(5.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }

    @Composable
    private fun Item(icon: ImageVector, color: Color, title: String, sub: String, onClick: () -> Unit) {
        Card(Modifier.fillMaxWidth().clickable { onClick() }, shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(5.dp)) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Tile(icon, color)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(title, fontWeight = FontWeight.Bold, color = Ink)
                    Text(sub, fontSize = 12.sp, color = Ink.copy(alpha = 0.6f))
                }
                Icon(Icons.Default.ChevronRight, null, tint = Ink.copy(alpha = 0.4f))
            }
        }
    }

    @Composable
    private fun Switch2(icon: ImageVector, color: Color, title: String, sub: String, on: Boolean, badge: String? = null, change: (Boolean) -> Unit) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(5.dp)) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Tile(icon, color)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(title, fontWeight = FontWeight.Bold, color = Ink)
                    if (badge != null) Text(badge, fontSize = 11.sp, color = Color(0xFFD64545), modifier = Modifier.background(Color(0xFFFFE3E3), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                    Text(sub, fontSize = 12.sp, color = Ink.copy(alpha = 0.6f))
                }
                Switch(on, change)
            }
        }
    }

    @Composable
    private fun Hub() {
        var ask by remember { mutableStateOf(false) }
        val model = prefs.getString("gemini_model", "").orEmpty().ifBlank { "chuna nahi" }
        Group("ACCOUNT")
        Item(Icons.Default.Person, Color(0xFF2F7BFF), "Personal", "Tumhara naam aur Girl/Boy") { page = "personal" }
        Group("ASSISTANT")
        Item(Icons.Default.Favorite, Color(0xFFFF4F9A), "Voice & Personality", "Flirt mode, emotions, names, phone voice") { page = "persona" }
        Item(Icons.Default.RecordVoiceOver, Color(0xFF8A5CF6), "Voice Studio", "Gemini voice, ElevenLabs, meri files") { startActivity(Intent(this, VoiceEngineActivity::class.java)) }
        Item(Icons.Default.AutoAwesome, Color(0xFFFF9500), "AI model", "Abhi: $model") { page = "model" }
        Group("PRIVACY")
        Item(Icons.Default.VerifiedUser, Color(0xFF16B364), "Permissions", "Phone ke access dekho aur do") { page = "perms" }
        Item(Icons.Default.Delete, Color(0xFFE5484D), "Yaadei aur chat saaf karo", "Phone me saved sab kuch hat jayega") { ask = true }
        if (ask) AlertDialog(onDismissRequest = { ask = false }, title = { Text("Sab saaf kar dein?") }, text = { Text("Yaadei aur chat history hamesha ke liye delete ho jayegi.") },
            confirmButton = { TextButton({ prefs.edit().remove("memories").remove("chat").apply(); ask = false }) { Text("Delete") } },
            dismissButton = { TextButton({ ask = false }) { Text("Cancel") } })
    }

    @Composable
    private fun Personal() {
        var name by remember { mutableStateOf(prefs.getString("user_name", "").orEmpty()) }
        var bot by remember { mutableStateOf(prefs.getString("bot_name", "Maya").orEmpty()) }
        Card2 {
            Text("Tumhara naam", fontWeight = FontWeight.Bold)
            OutlinedTextField(name, { name = it; put("user_name", it.trim()) }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
        }
        Card2 {
            Text("Assistant ka naam", fontWeight = FontWeight.Bold)
            OutlinedTextField(bot, { bot = it; put("bot_name", it.trim().ifBlank { "Maya" }) }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
        }
    }

    @Composable
    private fun Persona() {
        var g by remember { mutableStateOf(gender) }
        var flirt by remember { mutableStateOf(prefs.getBoolean("flirt", true)) }
        var emo by remember { mutableStateOf(prefs.getBoolean("emotions", true)) }
        val defaultNick = if (g == "Girl") "Jaanu" else "Bhai"
        var nick by remember(g) { mutableStateOf(prefs.getString("nick_$g", defaultNick).orEmpty()) }
        Card2 {
            Text("Voice & Persona", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Girl" to "Girl \u2640", "Boy" to "Boy \u2642").forEach { (id, label) ->
                    Button({ g = id; put("gender", id) }, Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = if (g == id) Blue else Color(0xFFDDE7FB), contentColor = if (g == id) Color.White else Ink)) { Text(label) }
                }
            }
        }
        Switch2(Icons.Default.Favorite, Color(0xFFFF4F9A), "Flirt Mode", "OFF = Friendly / Normal Mode", flirt && emo) { flirt = it; flag("flirt", it) }
        Switch2(Icons.Default.Face, Color(0xFF8A5CF6), "Emotion Reactions", "Happy / Annoyed Expressions", emo) { emo = it; flag("emotions", it) }
        Card2 {
            Text("Names", fontWeight = FontWeight.Bold)
            var list by remember { mutableStateOf(prefs.getStringSet("names", setOf("Jaanu", "Bhai", "Behan")).orEmpty().toSet()) }
            var new by remember { mutableStateOf("") }
            fun save(s: Set<String>) { list = s; prefs.edit().putStringSet("names", s).apply() }
            fun pick(n: String) { nick = n; put("nick_$g", n) }
            list.sorted().forEach { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = n == nick, onClick = { pick(n) })
                    Text(n, color = Ink, modifier = Modifier.weight(1f))
                    TextButton({ new = n; save(list - n) }) { Text("Edit") }
                    TextButton({ save(list - n); if (n == nick) pick("") }) { Text("Delete") }
                }
            }
            OutlinedTextField(new, { new = it }, label = { Text("Naya nickname (default: $defaultNick)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button({ val n = new.trim(); save(list + n); pick(n); new = "" }, enabled = new.isNotBlank()) { Text("Add name") }
        }
        Card2 {
            Text("Phone voice ($g)", fontWeight = FontWeight.Bold)
            Text(if (voices.isEmpty()) "Offline Hindi voice nahi mili. Phone ki Text-to-speech settings me Hindi voice data install karein." else "Tap karke suno, jo natural lage wahi chuno.", fontSize = 12.sp, color = Color.Gray)
            var chosen by remember(g, voices) { mutableStateOf(prefs.getString("voice_$g", null)) }
            voices.forEachIndexed { i, v ->
                Row(Modifier.fillMaxWidth().clickable { chosen = v.name; put("voice_$g", v.name); preview("\u0928\u092e\u0938\u094d\u0924\u0947, \u092e\u0947\u0930\u0940 \u0906\u0935\u093e\u091c\u093c \u0915\u0948\u0938\u0940 \u0932\u0917\u0940?") }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = chosen == v.name, onClick = null)
                    Spacer(Modifier.width(10.dp))
                    Text("Voice ${i + 1}  (${v.name})", fontSize = 13.sp, color = Ink, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
        }
    }

    @Composable
    private fun ModelPage() {
        var key by remember { mutableStateOf("") }
        var current by remember { mutableStateOf(prefs.getString("gemini_model", "").orEmpty()) }
        fun load(k: String, save: Boolean) {
            busy = true; noteBad = false; note = "Models laa raha hoon..."
            thread {
                val r = runCatching { Gemini.models(k) }
                runOnUiThread {
                    busy = false
                    r.onSuccess { list ->
                        models = list
                        if (save) { put("gemini_key", Gemini.clean(k)); if (current.isBlank()) { current = Gemini.best(list); put("gemini_model", current) } }
                        note = "${list.size} models mile"
                    }.onFailure { noteBad = true; note = it.message ?: "Internet check karein" }
                }
            }
        }
        Card2 {
            Text("Gemini model", fontWeight = FontWeight.Bold)
            Text("Abhi: ${current.ifBlank { "chuna nahi" }}", color = Blue, fontWeight = FontWeight.SemiBold)
            Button({ load(prefs.getString("gemini_key", "").orEmpty(), false) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Choose model (list laao)") }
            models.forEach { m ->
                Row(Modifier.fillMaxWidth().clickable { current = m; put("gemini_model", m) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = m == current, onClick = null)
                    Spacer(Modifier.width(10.dp))
                    Text(m, fontSize = 14.sp, color = Ink, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
        }
        Card2 {
            Text("API key badlo", fontWeight = FontWeight.Bold)
            OutlinedTextField(key, { key = it }, label = { Text("Nayi API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Button({ load(key, true) }, enabled = key.isNotBlank() && !busy, modifier = Modifier.fillMaxWidth()) { Text("Check & save") }
        }
        if (note.isNotEmpty()) Text(note, color = if (noteBad) Color(0xFFD64545) else Ink)
    }

    @Composable
    private fun Perms() {
        var answered by remember { mutableStateOf(0) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answered++ }
        val t = tick + answered
        val appUri = Uri.parse("package:$packageName")
        val access = remember(t) { accessibilityOn() }
        val overlay = remember(t) { Settings.canDrawOverlays(this) }
        val battery = remember(t) { (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName) }
        val mic = remember(t) { granted(Manifest.permission.RECORD_AUDIO) }
        val contacts = remember(t) { granted(Manifest.permission.READ_CONTACTS) }
        val phoneList = mutableListOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 26) phoneList.add(Manifest.permission.ANSWER_PHONE_CALLS)
        val calls = remember(t) { phoneList.all { granted(it) } }
        val sms = remember(t) { granted(Manifest.permission.READ_SMS) && granted(Manifest.permission.SEND_SMS) }
        fun runtime(id: String, perms: Array<String>) {
            if (!prefs.getBoolean("asked_$id", false)) { flag("asked_$id", true); ask.launch(perms) }
            else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
        }
        Text("Allow these permissions for best experience", color = Ink.copy(alpha = 0.7f))
        Switch2(Icons.Default.Accessibility, Color(0xFF2F7BFF), "Accessibility Service", "Opens Phone Settings \u203A", access, "Required") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        Switch2(Icons.Default.Layers, Color(0xFF8A5CF6), "Display Over Other Apps", "App on Top \u00B7 Opens Phone Settings \u203A", overlay, "Required") { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri)) }
        Switch2(Icons.Default.Mic, Color(0xFF16B364), "Microphone", "Voice input ke liye", mic, "Required") { runtime("mic", arrayOf(Manifest.permission.RECORD_AUDIO)) }
        Switch2(Icons.Default.BatteryChargingFull, Color(0xFFFF9500), "Background unlimited", "Battery optimization band karo", battery, "Required") { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appUri)) }
        Switch2(Icons.Default.Phone, Color(0xFF16B364), "Calls (Answer & Dial)", "Opens Phone Settings \u203A", calls) { runtime("calls", phoneList.toTypedArray()) }
        Switch2(Icons.Default.Contacts, Color(0xFF2F7BFF), "Contacts", "Naam se contact dhoondhna", contacts) { runtime("contacts", arrayOf(Manifest.permission.READ_CONTACTS)) }
        Switch2(Icons.Default.Sms, Color(0xFF8A5CF6), "SMS Read & Write (Optional)", "Message padhna aur bhejna", sms) { runtime("sms", arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS)) }
        if (!(access && overlay && mic && battery)) {
            Row(Modifier.fillMaxWidth().background(Color(0xFFFFF3C4), RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = Color(0xFFE0A100))
                Spacer(Modifier.width(10.dp))
                Text("Hey! Give me permission first", fontWeight = FontWeight.SemiBold, color = Ink)
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
