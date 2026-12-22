package com.snehanshu.voiceassistant

import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

class VoiceEngineActivity : ComponentActivity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var speaker: Speaker
    private var phoneTts: TextToSpeech? = null
    private var ready = false
    private var status by mutableStateOf("")

    private val girlVoices = listOf("Kore", "Zephyr", "Leda", "Aoede")
    private val boyVoices = listOf("Puck", "Charon", "Fenrir", "Orus")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("assistant_prefs", MODE_PRIVATE)
        phoneTts = TextToSpeech(this) { s ->
            ready = s == TextToSpeech.SUCCESS
            if (ready) phoneTts?.language = Locale("hi", "IN")
        }
        speaker = Speaker(this, prefs) { t -> if (ready) phoneTts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "vs") }
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF2F7BFF))) { Studio() } }
    }

    private fun nameOf(u: Uri): String = contentResolver.query(u, null, null, null, null)?.use {
        if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
    } ?: "file"

    private fun save(key: String, value: String) = prefs.edit().putString(key, value).apply()

    @Composable
    private fun Studio() {
        val gender = prefs.getString("gender", "Boy").orEmpty()
        var engine by remember { mutableStateOf(prefs.getString("engine", "phone").orEmpty()) }
        var gv by remember { mutableStateOf(prefs.getString("gv_$gender", if (gender == "Girl") "Kore" else "Puck").orEmpty()) }
        var elKey by remember { mutableStateOf(prefs.getString("el_key", "").orEmpty()) }
        var elGirl by remember { mutableStateOf(prefs.getString("el_voice_Girl", "").orEmpty()) }
        var elBoy by remember { mutableStateOf(prefs.getString("el_voice_Boy", "").orEmpty()) }
        var picked by remember { mutableStateOf<List<Uri>>(emptyList()) }
        var applied by remember { mutableStateOf(prefs.getString("onnx_files", "").orEmpty()) }
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked = it }
        fun choose(e: String) { engine = e; save("engine", e) }

        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFEAF1FF), Color(0xFFD6E3FA)))).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Voice Studio", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF14213D))
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Awaaz ka engine", fontWeight = FontWeight.Bold)
                    listOf("phone" to "Phone voice (offline)", "gemini" to "Google Gemini voice", "eleven" to "ElevenLabs", "onnx" to "Meri files (ONNX)").forEach { (id, label) ->
                        Row(Modifier.fillMaxWidth().clickable { choose(id) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = engine == id, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Text(label)
                        }
                    }
                    Text("Koi bhi engine na chale to phone voice apne aap bolegi.", fontSize = 12.sp, color = Color.Gray)
                }
            }
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Gemini voice ($gender)", fontWeight = FontWeight.Bold)
                    Text("Wahi Gemini API key use hoti hai jo setup me daali thi.", fontSize = 12.sp, color = Color.Gray)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (if (gender == "Girl") girlVoices else boyVoices).forEach { v ->
                            FilterChip(selected = gv == v, onClick = { gv = v; save("gv_$gender", v) }, label = { Text(v) })
                        }
                    }
                }
            }
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ElevenLabs", fontWeight = FontWeight.Bold)
                    OutlinedTextField(elKey, { elKey = it; save("el_key", it) }, label = { Text("API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(elGirl, { elGirl = it; save("el_voice_Girl", it) }, label = { Text("Girl voice ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(elBoy, { elBoy = it; save("el_voice_Boy", it) }, label = { Text("Boy voice ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Voice ID ElevenLabs ki Voices library me voice ke options se copy karein.", fontSize = 12.sp, color = Color.Gray)
                }
            }
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Meri voice files", fontWeight = FontWeight.Bold)
                    OutlinedButton({ pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Files chuno (model + voices)") }
                    picked.forEach { Text(nameOf(it), fontSize = 13.sp) }
                    Button({
                        val list = picked
                        status = "Files copy ho rahi hain..."
                        thread {
                            val dir = File(filesDir, "voice_files").apply { mkdirs() }
                            val names = runCatching {
                                list.map { u -> nameOf(u).also { n -> contentResolver.openInputStream(u)!!.use { i -> File(dir, n).outputStream().use { i.copyTo(it) } } } }
                            }.getOrNull()
                            runOnUiThread {
                                if (names == null) status = "Copy fail hua, dobara try karein"
                                else {
                                    applied = names.joinToString(", ")
                                    save("onnx_files", applied)
                                    choose("onnx")
                                    status = "Apply ho gayi"
                                }
                            }
                        }
                    }, enabled = picked.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Apply now") }
                    if (applied.isNotEmpty()) Text("Saved: $applied", fontSize = 12.sp)
                    Text("Files phone me save ho jati hain, par ONNX se bolna abhi shuru nahi hua. Tab tak phone voice bolegi.", fontSize = 12.sp, color = Color.Gray)
                }
            }
            Text(status, color = Color(0xFF14213D))
            Button({ speaker.speak("नमस्ते, मेरी आवाज़ कैसी लगी?", gender) }, Modifier.fillMaxWidth().height(54.dp)) { Text("Test voice") }
        }
    }

    override fun onDestroy() {
        speaker.stop()
        phoneTts?.shutdown()
        super.onDestroy()
    }
}
