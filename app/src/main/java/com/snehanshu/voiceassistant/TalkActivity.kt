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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

private val Ink = Color(0xFF14213D)
private val Accent = Color(0xFF2F7BFF)

class TalkActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private lateinit var prefs: SharedPreferences
    private lateinit var speaker: Speaker
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var phase by mutableStateOf(0) // 0 idle, 1 listening, 2 thinking, 3 speaking
    private var shown by mutableStateOf("Orb ya mic dabao aur boliye")
    private var tab by mutableStateOf(0)
    private var input by mutableStateOf("")
    private val chat = mutableStateListOf<Pair<Boolean, String>>()
    private val memories = mutableStateListOf<String>()
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listen() else reply("पहले आप माइक की परमिशन दो, तभी तो काम करूँगा!")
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
        speaker = Speaker(this, prefs) { t -> if (ttsReady) tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "talk") else phase = 0 }
        runCatching {
            JSONArray(prefs.getString("chat", "[]")).let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { chat.add(it.getBoolean("u") to it.getString("t")) } }
            JSONArray(prefs.getString("memories", "[]")).let { a -> for (i in 0 until a.length()) memories.add(a.getString(i)) }
        }
        tts = TextToSpeech(this, this)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Accent)) { Shell() } }
    }

    private fun saveChat() {
        val a = JSONArray()
        chat.takeLast(100).forEach { a.put(JSONObject().put("u", it.first).put("t", it.second)) }
        prefs.edit().putString("chat", a.toString()).apply()
    }

    private fun saveMemories() = prefs.edit().putString("memories", JSONArray(memories.toList()).toString()).apply()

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
        speaker.speak(text, gender)
    }

    private fun reply(text: String) {
        chat.add(false to text)
        saveChat()
        say(text)
    }

    private fun listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { askMic.launch(Manifest.permission.RECORD_AUDIO); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { reply("इस फोन में वॉइस रिकग्निशन नहीं मिला."); return }
        speaker.stop()
        tts?.stop()
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t.isNullOrBlank()) { phase = 0; shown = "Samajh nahi aaya, dobara bolo" } else handle(t)
            }
            override fun onError(error: Int) { phase = 0; shown = "Samajh nahi aaya, dobara bolo" }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        phase = 1
        shown = if (gender == "Girl") "Sun rahi hoon..." else "Sun raha hoon..."
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN"))
    }

    private val noise = setOf("खोल", "खोलो", "open", "kholo", "पर", "पे", "में", "करो", "कर", "सर्च", "search", "खोज", "चला", "की", "का", "को", "मेरे")
    private val aliases = mapOf("यूट्यूब" to "youtube", "व्हाट्सअप" to "whatsapp", "व्हाट्सएप" to "whatsapp", "क्रोम" to "chrome", "कैमरा" to "camera", "गैलरी" to "gallery", "सेटिंग" to "settings", "सेटिंग्स" to "settings", "फोन" to "phone")
    private val rememberWords = setOf("याद", "yaad", "रख", "रखना", "रखो", "rakh", "rakho", "remember")

    private fun submit() {
        val t = input.trim()
        if (t.isEmpty()) return
        input = ""
        handle(t)
    }

    private fun handle(text: String) {
        chat.add(true to text)
        saveChat()
        val words = text.lowercase(Locale.ROOT).split(" ").filter { it.isNotBlank() }
        if (words.count { it in rememberWords } >= 2 || ("remember" in words)) {
            val fact = words.filter { it !in rememberWords }.joinToString(" ")
            if (fact.isBlank()) { reply("क्या याद रखना है, बताओ?"); return }
            if (fact !in memories) memories.add(fact)
            saveMemories()
            reply("ठीक है, मैंने हमेशा के लिए याद रख लिया.")
            return
        }
        val rest = words.filter { it !in noise }.map { aliases[it] ?: it }
        val wantsOpen = words.any { it in setOf("खोल", "खोलो", "open", "kholo") }
        if ("youtube" in rest && words.any { it in setOf("सर्च", "search", "खोज", "चला") }) {
            val q = rest.filter { it != "youtube" }.joinToString(" ")
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(q)}")))
            reply("ठीक है, यूट्यूब पर खोज रहा हूँ.")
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
                reply("ठीक है, खोल रहा हूँ.")
                return
            }
        }
        ask()
    }

    private fun ask() {
        phase = 2
        shown = "Soch raha hoon..."
        val key = prefs.getString("gemini_key", "").orEmpty()
        val model = prefs.getString("gemini_model", "").orEmpty()
        val bot = prefs.getString("bot_name", "Maya").orEmpty()
        val mood = if (!prefs.getBoolean("emotions", true)) "Normal aur vinamr tone me baat karo."
            else if (prefs.getBoolean("flirt", true)) "Thoda khush aur flirty andaaz me baat karo." else "Khush aur dostana andaaz me baat karo."
        val remembered = if (memories.isEmpty()) "abhi kuch nahi" else memories.joinToString("; ")
        val system = "Tum '$bot' ho, ek Hindi voice assistant. Tum ek ${if (gender == "Girl") "ladki ho, apne liye feminine" else "ladke ho, apne liye masculine"} shabd use karo. " +
            "User ko '$callName' bulao. $mood Jawab sirf Devanagari Hindi me, 1 se 2 chhote vakya, bina emoji aur markdown ke. " +
            "User ke baare me yaad ki hui baatein: $remembered. Agar user koi sthayi baat bataye (naam, pasand, rishte, aadat), to jawab ke aakhir me [[SAVE: chhota tathya]] likho."
        val recent = chat.takeLast(10).dropWhile { !it.first }
        thread {
            val raw = runCatching {
                val c = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 20000
                c.readTimeout = 30000
                c.setRequestProperty("x-goog-api-key", key)
                c.setRequestProperty("Content-Type", "application/json")
                val part = { t: String -> JSONArray().put(JSONObject().put("text", t)) }
                val contents = JSONArray()
                recent.forEach { contents.put(JSONObject().put("role", if (it.first) "user" else "model").put("parts", part(it.second))) }
                val body = JSONObject().put("systemInstruction", JSONObject().put("parts", part(system))).put("contents", contents)
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                check(c.responseCode == 200) { "error ${c.responseCode}" }
                JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
            }.getOrNull()
            runOnUiThread {
                if (raw == null) { reply("इंटरनेट या एपीआई की में दिक्कत आ रही है."); return@runOnUiThread }
                val save = Regex("\\[\\[SAVE:(.*?)]]")
                val found = save.findAll(raw).map { it.groupValues[1].trim() }.filter { it.isNotBlank() && it !in memories }.toList()
                if (found.isNotEmpty()) { memories.addAll(found); saveMemories() }
                reply(raw.replace(save, "").trim().ifBlank { "ठीक है." })
            }
        }
    }

    @Composable
    private fun Shell() {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFEAF1FF), Color(0xFFD6E3FA)))).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ startActivity(Intent(this@TalkActivity, MainActivity::class.java)) }) { Icon(Icons.Default.Menu, "Settings", tint = Ink) }
                Text(prefs.getString("bot_name", "Maya").orEmpty(), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
                TextButton({ startActivity(Intent(this@TalkActivity, VoiceEngineActivity::class.java)) }) { Text("Voice Studio") }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) { 0 -> HomeTab(); 1 -> MemoryTab(); else -> ChatTab() }
            }
            if (tab != 1) InputBar()
            BottomBar()
        }
    }

    @Composable
    private fun HomeTab() {
        val anim = rememberInfiniteTransition(label = "orb")
        val amp = when (phase) { 1 -> 0.14f; 3 -> 0.10f; 2 -> 0.06f; else -> 0.03f }
        val pulse by anim.animateFloat(1f - amp, 1f, infiniteRepeatable(tween(if (phase == 1) 600 else 1400), RepeatMode.Reverse), label = "pulse")
        val wave by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "wave")
        val tint = when (phase) { 1 -> Color(0xFF14D68A); 2 -> Color(0xFFFFB020); 3 -> Color(0xFFFF5CB8); else -> Accent }
        val mood = if (!prefs.getBoolean("emotions", true)) "Normal" else if (prefs.getBoolean("flirt", true)) "Pyaar" else "Khush"
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Abhi tak jaag rahe ho,", color = Ink.copy(alpha = 0.7f), fontSize = 20.sp, modifier = Modifier.fillMaxWidth())
            Text(callName, color = Ink, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.fillMaxWidth())
            Canvas(Modifier.padding(vertical = 14.dp).size(250.dp).clickable { if (phase == 1) recognizer?.stopListening() else listen() }) {
                val r = size.minDimension / 2
                for (i in 0..2) {
                    val q = (wave + i / 3f) % 1f
                    drawCircle(tint.copy(alpha = 0.28f * (1f - q)), r * (0.55f + 0.45f * q) * pulse)
                }
                drawCircle(Brush.radialGradient(listOf(Color.White, tint, Color(0xFF5B3BFF)), radius = r * 0.6f * pulse), r * 0.6f * pulse)
            }
            Text(shown, color = Ink, fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp))
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoCard("Aaj", SimpleDateFormat("EEE, d MMM", Locale.ENGLISH).format(Date()), Modifier.weight(1f))
                InfoCard("Mood", mood, Modifier.weight(1f))
                InfoCard("Yaadei", "${memories.size} saved", Modifier.weight(1f))
            }
        }
    }

    @Composable
    private fun InfoCard(title: String, value: String, modifier: Modifier) {
        Card(modifier, shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(6.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text(title, color = Ink.copy(alpha = 0.6f), fontSize = 12.sp)
                Text(value, color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }

    @Composable
    private fun ChatTab() {
        val list = rememberLazyListState()
        LaunchedEffect(chat.size) { if (chat.isNotEmpty()) list.animateScrollToItem(chat.size - 1) }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Chat", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
                TextButton({ chat.clear(); saveChat() }) { Text("Clear") }
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chat.toList()) { (mine, text) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Surface(shape = RoundedCornerShape(20.dp), color = if (mine) Accent else Color.White, modifier = Modifier.widthIn(max = 290.dp), shadowElevation = 3.dp) {
                            Text(text, color = if (mine) Color.White else Ink, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MemoryTab() {
        var fact by remember { mutableStateOf("") }
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Yaadei", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Text("Jo yahan likha hai wo phone me hamesha save rahega, jab tak aap delete na karo.", color = Ink.copy(alpha = 0.7f), fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(fact, { fact = it }, placeholder = { Text("Kuch yaad rakhne ko likho") }, singleLine = true, shape = RoundedCornerShape(18.dp), modifier = Modifier.weight(1f))
                TextButton({ val f = fact.trim(); if (f.isNotEmpty() && f !in memories) { memories.add(f); saveMemories() }; fact = "" }) { Text("Add") }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(memories.toList()) { m ->
                    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(4.dp)) {
                        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(m, color = Ink, modifier = Modifier.weight(1f))
                            IconButton({ memories.remove(m); saveMemories() }) { Icon(Icons.Default.Delete, "Delete", tint = Color(0xFFD64545)) }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun InputBar() {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, placeholder = { Text("${prefs.getString("bot_name", "Maya")} se kuch bhi poochho...") }, singleLine = true,
                shape = RoundedCornerShape(26.dp), colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White), modifier = Modifier.weight(1f))
            IconButton({ submit() }) { Icon(Icons.Default.Send, "Send", tint = Accent) }
        }
    }

    @Composable
    private fun BottomBar() {
        Card(Modifier.fillMaxWidth().padding(10.dp), shape = RoundedCornerShape(30.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(10.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tab("Home", Icons.Default.Home, 0, Modifier.weight(1f))
                Tab("Yaadei", Icons.Default.Star, 1, Modifier.weight(1f))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(58.dp).background(Brush.radialGradient(listOf(Color(0xFF6FA8FF), Accent)), CircleShape).clickable { tab = 0; if (phase == 1) recognizer?.stopListening() else listen() }, contentAlignment = Alignment.Center) {
                        Icon(if (phase == 1) Icons.Default.Stop else Icons.Default.Mic, "Mic", tint = Color.White)
                    }
                }
                Tab("Chat", Icons.Default.Chat, 2, Modifier.weight(1f))
            }
        }
    }

    @Composable
    private fun Tab(label: String, icon: ImageVector, index: Int, modifier: Modifier) {
        val on = tab == index
        Column(modifier.clickable { tab = index }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, tint = if (on) Accent else Ink.copy(alpha = 0.5f))
            Text(label, fontSize = 11.sp, color = if (on) Accent else Ink.copy(alpha = 0.5f), fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
        }
    }

    override fun onDestroy() {
        if (::speaker.isInitialized) speaker.stop()
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
