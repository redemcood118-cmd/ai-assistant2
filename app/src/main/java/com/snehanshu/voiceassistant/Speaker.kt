package com.snehanshu.voiceassistant

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Speaks with the engine chosen in Voice Studio; any failure falls back to the phone voice. */
class Speaker(private val ctx: Context, private val prefs: SharedPreferences, private val phone: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var track: AudioTrack? = null
    private var ticket = 0

    fun speak(text: String, gender: String) {
        stop()
        val mine = ++ticket
        val engine = prefs.getString("engine", "phone")
        if (engine != "gemini" && engine != "eleven") { phone(text); return }
        thread {
            val ok = runCatching { if (engine == "gemini") gemini(text, gender, mine) else eleven(text, gender, mine) }.isSuccess
            if (!ok) main.post { if (mine == ticket) phone(text) }
        }
    }

    fun stop() {
        ticket++
        runCatching { player?.release() }
        runCatching { track?.release() }
        player = null
        track = null
    }

    private fun post(url: String, key: Pair<String, String>, body: JSONObject): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 20000
        c.readTimeout = 60000
        c.setRequestProperty(key.first, key.second)
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        check(c.responseCode == 200) { "error ${c.responseCode}" }
        return c
    }

    private fun ttsModel(key: String): String {
        prefs.getString("gemini_tts_model", null)?.let { return it }
        val c = URL("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200").openConnection() as HttpURLConnection
        c.setRequestProperty("x-goog-api-key", key)
        check(c.responseCode == 200)
        val a = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("models")
        val best = (0 until a.length()).map { a.getJSONObject(it) }
            .filter { "generateContent" in it.optJSONArray("supportedGenerationMethods")?.toString().orEmpty() }
            .map { it.getString("name").removePrefix("models/") }
            .filter { "tts" in it }.maxOrNull() ?: error("no tts model")
        prefs.edit().putString("gemini_tts_model", best).apply()
        return best
    }

    private fun gemini(text: String, gender: String, mine: Int) {
        val key = prefs.getString("gemini_key", "").orEmpty()
        val voice = prefs.getString("gv_$gender", if (gender == "Girl") "Kore" else "Puck").orEmpty()
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("AUDIO")).put("speechConfig",
                JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)))))
        val c = post("https://generativelanguage.googleapis.com/v1beta/models/${ttsModel(key)}:generateContent", "x-goog-api-key" to key, body)
        val data = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData").getString("data")
        val pcm = Base64.decode(data, Base64.DEFAULT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(24000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(pcm.size).setTransferMode(AudioTrack.MODE_STATIC).build()
        t.write(pcm, 0, pcm.size)
        main.post { if (mine == ticket) { track = t; t.play() } else t.release() }
    }

    private fun eleven(text: String, gender: String, mine: Int) {
        val voiceId = prefs.getString("el_voice_$gender", "").orEmpty().trim()
        check(voiceId.isNotEmpty())
        val body = JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2")
        val c = post("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128", "xi-api-key" to prefs.getString("el_key", "").orEmpty().trim(), body)
        val f = File(ctx.cacheDir, "eleven.mp3")
        c.inputStream.use { i -> f.outputStream().use { i.copyTo(it) } }
        main.post {
            if (mine != ticket) return@post
            player = MediaPlayer().apply { setDataSource(f.path); prepare(); start() }
        }
    }
}
