package com.snehanshu.voiceassistant

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Shared Gemini REST helper. Errors carry Google's own message so the real reason is visible. */
object Gemini {
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"

    fun clean(key: String) = key.filter { !it.isWhitespace() && it != '"' && it != '\'' }

    fun request(path: String, rawKey: String, body: String? = null): String {
        val key = clean(rawKey)
        check(key.isNotEmpty()) { "API key khaali hai" }
        var last = ""
        for (viaQuery in listOf(false, true)) {
            val url = BASE + path + if (viaQuery) (if ("?" in path) "&" else "?") + "key=$key" else ""
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 20000
            c.readTimeout = 60000
            if (!viaQuery) c.setRequestProperty("x-goog-api-key", key)
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code == 200) return c.inputStream.bufferedReader().readText()
            val err = c.errorStream?.bufferedReader()?.readText().orEmpty()
            val msg = runCatching { JSONObject(err).getJSONObject("error").getString("message") }.getOrDefault(err.take(150))
            last = "Error $code: $msg"
            if (code != 400 && code != 401 && code != 403) break
        }
        error(last)
    }

    fun models(key: String): List<String> {
        val a = JSONObject(request("/models?pageSize=200", key)).getJSONArray("models")
        val list = (0 until a.length()).map { a.getJSONObject(it) }
            .filter { "generateContent" in it.optJSONArray("supportedGenerationMethods")?.toString().orEmpty() }
            .map { it.getString("name").removePrefix("models/") }
            .filter { n -> n.startsWith("gemini") && listOf("image", "tts", "embedding", "live", "audio").none { it in n } }
            .sortedDescending()
        check(list.isNotEmpty()) { "Koi Gemini model nahi mila" }
        return list
    }

    fun best(list: List<String>) = list.firstOrNull { it == "gemini-flash-latest" }
        ?: list.firstOrNull { "flash" in it && "lite" !in it } ?: list.first()
}
