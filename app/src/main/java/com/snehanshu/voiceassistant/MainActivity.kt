package com.snehanshu.voiceassistant

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val Navy = Color(0xFF07152F)
private val Blue = Color(0xFF1769FF)
private val Cyan = Color(0xFF36D9FF)
private val Ink = Color(0xFF14213D)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var availableHindiVoices: List<Voice> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        val prefs = getSharedPreferences("assistant_prefs", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Color(0xFFF4F7FF))) {
                AssistantApp(
                    initialName = prefs.getString("user_name", "") ?: "",
                    onSaveName = { prefs.edit().putString("user_name", it).apply() },
                    onSpeak = { text, gender ->
                        if (ttsReady) speakWithPhoneVoice(text, gender)
                    },
                    phoneVoiceStatus = {
                        if (!ttsReady) "Phone TTS is initializing"
                        else if (availableHindiVoices.isEmpty()) "Hindi voice not found; Android default voice will be used"
                        else "Hindi voice available • offline voices preferred"
                    }
                )
            }
        }
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            val all = tts?.voices.orEmpty()
            availableHindiVoices = all.filter {
                it.locale.language == "hi" && !it.isNetworkConnectionRequired
            }.sortedBy { it.name }
        }
    }

    private fun speakWithPhoneVoice(text: String, gender: String) {
        val engine = tts ?: return
        val selected = availableHindiVoices.firstOrNull { voice ->
            val n = voice.name.lowercase(Locale.ROOT)
            if (gender == "Girl") n.contains("female") || n.contains("woman") || n.contains("girl")
            else n.contains("male") || n.contains("man") || n.contains("boy")
        } ?: availableHindiVoices.firstOrNull()
        if (selected != null) engine.voice = selected
        else engine.language = Locale("hi", "IN")
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun AssistantApp(
    initialName: String,
    onSaveName: (String) -> Unit,
    onSpeak: (String, String) -> Unit,
    phoneVoiceStatus: () -> String
) {
    var userName by remember { mutableStateOf(initialName) }
    var savedName by remember { mutableStateOf(initialName) }
    var gender by remember { mutableStateOf("Boy") }
    var screen by remember { mutableStateOf(if (initialName.isBlank()) "onboarding" else "home") }
    var engine by remember { mutableStateOf("Phone TTS") }
    var advancedModel by remember { mutableStateOf<Uri?>(null) }
    var advancedConfig by remember { mutableStateOf<Uri?>(null) }
    var sampleText by remember { mutableStateOf("Namaste! Main aapka AI assistant hoon.") }
    var status by remember { mutableStateOf("Ready") }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { advancedModel = uri; status = "ONNX model selected. Matching JSON config bhi select karein." }
    }
    val configPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { advancedConfig = uri; status = "Model files selected. Advanced runtime activation is not yet available in this build." }
    }

    when (screen) {
        "onboarding" -> {
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF061A46), Color(0xFF1677E8), Color(0xFFF5F8FF)))).padding(24.dp), verticalArrangement = Arrangement.Center) {
                Text("MAYA", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp)
                Spacer(Modifier.height(18.dp))
                Text("What should I call you?", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(24.dp))
                OutlinedTextField(value = userName, onValueChange = { userName = it }, label = { Text("Enter your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(18.dp))
                Button(onClick = { if (userName.trim().isNotEmpty()) { savedName = userName.trim(); onSaveName(savedName); screen = "home" } }, enabled = userName.isNotBlank(), modifier = Modifier.fillMaxWidth().height(54.dp)) { Text("Continue  →") }
            }
        }
        "settings" -> {
            Scaffold(topBar = { TopAppBarCompat("Settings") { screen = "home" } }) { pad ->
                LazyColumn(Modifier.fillMaxSize().padding(pad).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item { Text("Voice & Persona", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf("Boy", "Girl").forEach { item ->
                                FilterChip(selected = gender == item, onClick = { gender = item }, label = { Text(if (item == "Boy") "Boy  ♂" else "Girl  ♀") })
                            }
                        }
                    }
                    item { Text("TTS Engine", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink) }
                    item {
                        Card(shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = engine == "Phone TTS", onClick = { engine = "Phone TTS" })
                                    Column(Modifier.weight(1f)) {
                                        Text("Phone TTS", fontWeight = FontWeight.Bold)
                                        Text("Use the phone's installed offline Hindi voices", fontSize = 12.sp, color = Color.Gray)
                                    }
                                    AssistChip(onClick = { engine = "Phone TTS" }, label = { Text("Default") })
                                }
                                Divider()
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = engine == "Advanced TTS", onClick = { engine = "Advanced TTS" })
                                    Column(Modifier.weight(1f)) {
                                        Text("Advanced TTS", fontWeight = FontWeight.Bold)
                                        Text("Import your own ONNX + JSON model files", fontSize = 12.sp, color = Color.Gray)
                                    }
                                }
                                OutlinedButton(onClick = { modelPicker.launch(arrayOf("application/octet-stream", "application/onnx", "*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Choose ONNX model file") }
                                OutlinedButton(onClick = { configPicker.launch(arrayOf("application/json", "*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Choose model JSON file") }
                                Text("Model: ${if (advancedModel == null) "Not selected" else "Selected"}  •  Config: ${if (advancedConfig == null) "Not selected" else "Selected"}", fontSize = 12.sp, color = Color.Gray)
                                Text("Advanced model playback is not enabled in this starter build; Phone TTS remains the working fallback.", fontSize = 12.sp, color = Color(0xFF9A5B00))
                            }
                        }
                    }
                    item { Text("Phone voice availability", fontWeight = FontWeight.Bold) }
                    item { Text(phoneVoiceStatus(), color = Color.Gray, fontSize = 13.sp) }
                    item { OutlinedTextField(value = sampleText, onValueChange = { sampleText = it }, label = { Text("Test speech") }, modifier = Modifier.fillMaxWidth(), minLines = 2) }
                    item { Button(onClick = { onSpeak(sampleText, gender); status = "Phone TTS test requested" }, modifier = Modifier.fillMaxWidth()) { Text("Test selected phone voice") } }
                    item { Text(status, color = Color.Gray, fontSize = 12.sp) }
                    item { Text("User: $savedName", color = Color.Gray) }
                }
            }
        }
        else -> {
            Scaffold(topBar = {
                Row(Modifier.fillMaxWidth().background(Color(0xFFF4F7FF)).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("MAYA", color = Ink, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { screen = "settings" }) { Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Ink) }
                }
            }) { pad ->
                Column(Modifier.fillMaxSize().padding(pad).background(Brush.verticalGradient(listOf(Color(0xFF071A44), Color(0xFF0A397A), Color(0xFFF4F7FF)))).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(24.dp))
                    Text("Hello, $savedName", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("Your voice assistant", color = Color(0xFFB9D9FF))
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(218.dp).background(Brush.radialGradient(listOf(Cyan, Blue, Color(0xFF4127B8))), CircleShape).border(2.dp, Color(0xFF8EEBFF), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Mic, contentDescription = "Voice assistant", tint = Color.White, modifier = Modifier.size(74.dp))
                    }
                    Spacer(Modifier.height(26.dp))
                    Text("Ready to listen", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = { onSpeak("Namaste $savedName! Main aapki madad ke liye taiyar hoon.", gender) }, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text("Test voice") }
                    Spacer(Modifier.weight(1f))
                    Text("TTS: $engine", color = Color(0xFF24406D), fontSize = 12.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopAppBarCompat(title: String, back: () -> Unit) {
    TopAppBar(title = { Text(title, fontWeight = FontWeight.Bold) }, navigationIcon = {
        IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
    })
}
