package com.snehanshu.voiceassistant

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.concurrent.thread

class AssistantService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}

class SetupActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private lateinit var prefs: SharedPreferences
    private var tts: TextToSpeech? = null
    private var ttsReady by mutableStateOf(false)
    private var resumeTick by mutableStateOf(0)
    private var step by mutableStateOf(0)
    private var models by mutableStateOf<List<String>>(emptyList())
    private var message by mutableStateOf("")
    private var failed by mutableStateOf(false)
    private var busy by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("assistant_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("setup_done", false) && accessibilityOn() && Settings.canDrawOverlays(this) && batteryOk()) {
            openHome()
            return
        }
        step = when {
            prefs.getString("user_name", "").isNullOrBlank() -> 0
            prefs.getString("gemini_model", "").isNullOrBlank() -> 1
            else -> 2
        }
        tts = TextToSpeech(this, this)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF38D5FF))) { Setup() } }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val engine = tts ?: return
        engine.language = Locale("hi", "IN")
        engine.voices.orEmpty()
            .filter { it.locale.language == "hi" && !it.isNetworkConnectionRequired }
            .sortedByDescending { it.quality }
            .firstOrNull { v -> listOf("#male", "_male", "-hid-", "-hie-").any { it in v.name.lowercase(Locale.ROOT) } }
            ?.let { engine.voice = it }
        ttsReady = true
    }

    private fun say(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "setup")
    }

    private fun openHome() {
        startActivity(Intent(this, TalkActivity::class.java))
        finish()
    }

    private fun batteryOk() = (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)

    private fun accessibilityOn(): Boolean {
        val me = ComponentName(this, AssistantService::class.java)
        return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun checkKey(raw: String) {
        busy = true
        failed = false
        message = "API key check ho rahi hai..."
        say("आपकी एपीआई की चेक कर रहा हूँ, रुको.")
        thread {
            val result = runCatching { Gemini.models(raw) }
            runOnUiThread {
                busy = false
                result.onSuccess { list ->
                    models = list
                    prefs.edit().putString("gemini_key", Gemini.clean(raw)).putString("gemini_model", Gemini.best(list)).apply()
                    message = "API key successfully set ho gayi"
                    say("आपकी एपीआई की सफलतापूर्वक सेट हो गई है.")
                }.onFailure {
                    failed = true
                    message = it.message ?: "Internet check karein"
                    say("एपीआई की चेक नहीं हो पाई. दोबारा कोशिश करो.")
                }
            }
        }
    }

    @Composable
    private fun Setup() {
        var name by remember { mutableStateOf("") }
        var gender by remember { mutableStateOf(prefs.getString("gender", "Boy").orEmpty()) }
        var key by remember { mutableStateOf("") }
        var model by remember(models) { mutableStateOf(prefs.getString("gemini_model", "").orEmpty()) }
        LaunchedEffect(ttsReady, step) {
            when (step) {
                0 -> say("नमस्ते! पहले आवाज़ चुनो, लड़का या लड़की. फिर अपना नाम लिखो.")
                1 -> say("मुझे शुरू करने के लिए पहले गूगल जेमिनी की एपीआई की लेकर आओ. नीचे गेट की पर क्लिक करो.")
                2 -> say("चलो, अब मुझे परमिशन दो.")
            }
        }
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF050816), Color(0xFF15206B), Color(0xFF2A0F52))))
            .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Orb()
            Text(listOf("What should I call you?", "Gemini API key", "Permissions dijiye")[step], color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            when (step) {
                0 -> {
                    Text("Choose your voice", color = Color(0xFFBFE9FF))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf("Boy" to "Boy Voice ♂", "Girl" to "Girl Voice ♀").forEach { (g, label) ->
                            val on = gender == g
                            OutlinedButton({ gender = g; prefs.edit().putString("gender", g).apply() }, Modifier.weight(1f).height(72.dp), shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(if (on) 3.dp else 1.dp, if (on) Color(0xFF38D5FF) else Color(0x55FFFFFF)),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = if (on) Color(0x3338D5FF) else Color.Transparent, contentColor = Color.White)) { Text(label, fontWeight = FontWeight.Bold) }
                        }
                    }
                    OutlinedTextField(name, { name = it }, label = { Text("Enter your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Big("Continue", name.isNotBlank()) {
                        prefs.edit().putString("user_name", name.trim()).putString("gender", gender).apply()
                        say("अच्छा, आपका नाम ${name.trim()} है! तो चलो सेटअप शुरू करते हैं.")
                        step = 1
                    }
                }
                1 -> {
                    OutlinedButton({ startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }, Modifier.fillMaxWidth()) { Text("Get API key") }
                    OutlinedTextField(key, { key = it; models = emptyList() }, label = { Text("API key yahan paste karein") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    Big(if (busy) "Checking..." else "Submit", key.isNotBlank() && !busy) { checkKey(key) }
                    Text(message, color = if (failed) Color(0xFFFF8A8A) else Color(0xFFBFE9FF))
                    if (models.isNotEmpty()) {
                        Text("Model chunein", color = Color.White, fontWeight = FontWeight.Bold)
                        Big("Aage badhein", true) { step = 2 }
                        models.forEach { m ->
                            Row(Modifier.fillMaxWidth().clickable { model = m; prefs.edit().putString("gemini_model", m).apply() }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = m == model, onClick = null)
                                Spacer(Modifier.width(10.dp))
                                Text(m, color = Color.White)
                            }
                        }
                    }
                }
                else -> {
                    val access = remember(resumeTick) { accessibilityOn() }
                    val overlay = remember(resumeTick) { Settings.canDrawOverlays(this@SetupActivity) }
                    val battery = remember(resumeTick) { batteryOk() }
                    val app = Uri.parse("package:$packageName")
                    Need("Accessibility", access) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    Need("App on top", overlay) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app)) }
                    Need("Background unlimited", battery) { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)) }
                    Text("Accessibility greyed out ho to: App info > menu > Allow restricted settings", color = Color(0xFFBFC8FF), fontSize = 12.sp)
                    Big("Start", access && overlay && battery) {
                        prefs.edit().putBoolean("setup_done", true).apply()
                        openHome()
                    }
                }
            }
        }
    }

    @Composable
    private fun Big(text: String, enabled: Boolean, onClick: () -> Unit) {
        Button(onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text(text) }
    }

    @Composable
    private fun Need(title: String, on: Boolean, open: () -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, modifier = Modifier.weight(1f))
            Switch(on, { open() })
        }
    }

    @Composable
    private fun Orb() {
        val anim = rememberInfiniteTransition(label = "orb")
        val p by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "wave")
        Canvas(Modifier.size(200.dp)) {
            val r = size.minDimension / 2
            for (i in 0..2) {
                val q = (p + i / 3f) % 1f
                drawCircle(Color(0xFF38D5FF).copy(alpha = 0.35f * (1f - q)), r * (0.5f + 0.5f * q))
            }
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFF38D5FF), Color(0xFF6A3BFF)), radius = r * 0.55f), r * 0.55f)
        }
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}
