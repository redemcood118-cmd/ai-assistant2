package com.snehanshu.voiceassistant

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings as GearIcon
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class TalkActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private lateinit var prefs: SharedPreferences
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var phase by mutableStateOf(0) // 0 idle, 1 listening, 2 thinking, 3 speaking
    private var shown by mutableStateOf("Orb ko tap karke boliye")
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listen() else say("पहले आप माइक की परमिशन दो, तभी तो काम करूँगा!")
    }

    private val gender get() = prefs.getString("gender", "Boy").orEmpty()
    private val callName get() = "${prefs.getString("nick_$gender", if (gender == "Girl") "Jaanu" else "Bhai")} ${prefs.getString("user_name", "")}".trim()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("assistant_prefs", MODE_PRIVATE)
        if (!prefs.getBoolean("setup_done", false) || !Settings.canDrawOverlays(this)) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        tts = TextToSpeech(this, this)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF38D5FF))) { Home() } }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val engine = tts ?: return
        engine.language = Locale("hi", "IN")
        val hints = if (gender == "Girl") listOf("female", "-hia-", "-hic-") else listOf("#male", "_male", "-hid-", "-hie-")
        val all = engine.voices.orEmpty().filter { it.locale.language == "hi" && !it.isNetworkConnectionRequired }.sortedByDescending { it.quality }
        (all.firstOrNull { it.name == prefs.getString("voice_$gender", null) }
            ?: all.firstOrNull { v -> hints.any { it in v.name.lowercase(Locale.ROOT) } })?.let { engine.voice = it }
        ttsReady = true
    }

    private fun say(text: String) {
        shown = text
        phase = 3
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "talk") else phase = 0
    }

    private fun listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { askMic.launch(Manifest.permission.RECORD_AUDIO); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { say("इस फोन में वॉइस रिकग्निशन नहीं मिला."); return }
        tts?.stop()
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t.isNullOrBlank()) { phase = 0; shown = "Samajh nahi aaya, dobara tap karein" } else handle(t)
            }
            override fun onError(error: Int) { phase = 0; shown = "Samajh nahi aaya, dobara tap karein" }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        phase = 1
        shown = "Sun raha hoon..."
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN"))
    }

    private val noise = setOf("खोल", "खोलो", "open", "kholo", "पर", "पे", "में", "करो", "कर", "सर्च", "search", "खोज", "चला", "की", "का", "को", "मेरे")
    private val aliases = mapOf("यूट्यूब" to "youtube", "व्हाट्सअप" to "whatsapp", "व्हाट्सएप" to "whatsapp", "क्रोम" to "chrome", "कैमरा" to "camera", "गैलरी" to "gallery", "सेटिंग" to "settings", "सेटिंग्स" to "settings", "फोन" to "phone")

    private fun handle(text: String) {
        val words = text.lowercase(Locale.ROOT).split(" ").filter { it.isNotBlank() }
        val rest = words.filter { it !in noise }.map { aliases[it] ?: it }
        val wantsOpen = words.any { it in setOf("खोल", "खोलो", "open", "kholo") }
        if ("youtube" in rest && words.any { it in setOf("सर्च", "search", "खोज", "चला") }) {
            val q = rest.filter { it != "youtube" }.joinToString(" ")
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")))
            say("ठीक है, यूट्यूब पर खोज रहा हूँ.")
            return
        }
        if (wantsOpen && rest.isNotEmpty()) {
            val target = rest.joinToString(" ")
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val app = packageManager.queryIntentActivities(launcher, 0).firstOrNull {
                val label = it.loadLabel(packageManager).toString().lowercase(Locale.ROOT)
                target in label || label in target
            }
            if (app != null) {
                startActivity(packageManager.getLaunchIntentForPackage(app.activityInfo.packageName))
                say("ठीक है, खोल रहा हूँ.")
                return
            }
        }
        ask(text)
    }

    private fun ask(text: String) {
        phase = 2
        shown = "Soch raha hoon..."
        val key = prefs.getString("gemini_key", "").orEmpty()
        val model = prefs.getString("gemini_model", "").orEmpty()
        val bot = prefs.getString("bot_name", "Maya").orEmpty()
        val emotions = prefs.getBoolean("emotions", true)
        val mood = if (!emotions) "Normal aur vinamr tone me baat karo."
            else if (prefs.getBoolean("flirt", true)) "Thoda khush aur flirty andaaz me baat karo." else "Khush aur dostana andaaz me baat karo."
        val system = "Tum '$bot' ho, ek Hindi voice assistant. Tum ek ${if (gender == "Girl") "ladki ho, apne liye feminine" else "ladke ho, apne liye masculine"} shabd use karo. " +
            "User ko '$callName' bulao. $mood Jawab sirf Devanagari Hindi me, 1 se 2 chhote vakya, bina emoji aur markdown ke."
        thread {
            val reply = runCatching {
                val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 20000
                c.readTimeout = 30000
                c.setRequestProperty("x-goog-api-key", key)
                c.setRequestProperty("Content-Type", "application/json")
                val part = { t: String -> JSONArray().put(JSONObject().put("text", t)) }
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", part(system)))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", part(text))))
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                check(c.responseCode == 200) { "error ${c.responseCode}" }
                JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
            }.getOrNull()
            runOnUiThread { say(reply ?: "इंटरनेट या ए पी आई की में दिक्कत आ रही है.") }
        }
    }

    @Composable
    private fun Home() {
        val anim = rememberInfiniteTransition(label = "orb")
        val amp = when (phase) { 1 -> 0.14f; 3 -> 0.10f; 2 -> 0.06f; else -> 0.03f }
        val pulse by anim.animateFloat(1f - amp, 1f, infiniteRepeatable(tween(if (phase == 1) 600 else 1400), RepeatMode.Reverse), label = "pulse")
        val spin by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "wave")
        val tint = when (phase) { 1 -> Color(0xFF3DFFA0); 2 -> Color(0xFFFFC857); 3 -> Color(0xFFFF6AD5); else -> Color(0xFF38D5FF) }
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF050816), Color(0xFF15206B), Color(0xFF2A0F52)))).safeDrawingPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ startActivity(Intent(this@TalkActivity, MainActivity::class.java)) }) { Icon(Icons.Default.GearIcon, "Settings", tint = Color.White) }
                Spacer(Modifier.weight(1f))
                Text(prefs.getString("bot_name", "Maya").orEmpty(), color = Color(0xFFBFE9FF), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Canvas(Modifier.size(290.dp).clickable { if (phase == 1) { recognizer?.stopListening() } else listen() }) {
                val r = size.minDimension / 2
                for (i in 0..2) {
                    val q = (spin + i / 3f) % 1f
                    drawCircle(tint.copy(alpha = 0.30f * (1f - q)), r * (0.55f + 0.45f * q) * pulse)
                }
                drawCircle(Brush.radialGradient(listOf(Color.White, tint, Color(0xFF6A3BFF)), radius = r * 0.6f * pulse), r * 0.6f * pulse)
            }
            Spacer(Modifier.height(24.dp))
            Text(shown, color = Color.White, fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.weight(1f))
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
