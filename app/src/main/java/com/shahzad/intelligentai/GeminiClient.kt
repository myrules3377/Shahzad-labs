package com.shahzad.intelligentai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

object GeminiClient {
    const val PUBLIC_WEB_PREFIX = "PUBLIC_WEB_FALLBACK:"
    private val modelFallbackChain = listOf("gemini-3.8-flash", "gemini-flash-latest", "gemini-2.0-flash")

    /** Bounded retries and model fallback; public unauthenticated research is the final fallback. */
    suspend fun ask(apiKey: String, model: String, prompt: String, responseLanguage: String = ""): String = withContext(Dispatchers.IO) {
        appGuideAnswer(prompt)?.let { return@withContext "APP GUIDE • Shahzad premium\\n\\n" + it }
        val translation = Regex("(?is)^\\s*(?:please\\s+)?translate\\s+(.+?)\\s+(?:to|into)\\s+(English|Urdu|Roman Urdu|Hindi|Spanish|French|Arabic)\\s*[?.!]*\\s*$").matchEntire(prompt.substringAfterLast("User input:", prompt).trim())
        if (translation != null) {
            val translated = InternetAssistant.translate(translation.groupValues[1], translation.groupValues[2])
            return@withContext "ONLINE TRANSLATION • Free public service\\nTarget: ${translation.groupValues[2]}\\n\\n$translated\\n\\nSource: MyMemory public translation endpoint"
        }
        val preparedPrompt = if (responseLanguage.isNotBlank())
            prompt + "\\n\\nResponse language preference: Reply in $responseLanguage. Follow this preference unless the user explicitly changes it."
        else prompt
        var lastFailure: String? = null
        if (apiKey.isNotBlank()) {
            val models = (modelFallbackChain + model.trim()).filter { it.isNotBlank() }.distinct()
            modelLoop@ for (candidate in models) {
                for (attempt in 0..2) {
                    try {
                        return@withContext request(apiKey, candidate, preparedPrompt)
                    } catch (failure: Exception) {
                        lastFailure = failure.message ?: failure.javaClass.simpleName
                        val code = (failure as? GeminiRequestException)?.httpCode
                        val retryable = if (failure is GeminiRequestException) (code != null && code in setOf(408, 429, 500, 502, 503, 504)) else failure is IOException || failure is SocketTimeoutException
                        if (code == 401 || code == 403) break@modelLoop
                        if (retryable && attempt < 2) {
                            try { Thread.sleep(650L * (1L shl attempt)) }
                            catch (_: InterruptedException) { Thread.currentThread().interrupt() }
                        } else break
                    }
                }
            }
        } else {
            lastFailure = "No Gemini API key is saved (AI inactive)."
        }
        val publicAnswer = PublicWebClient.answer(prompt).let { answer ->
            if (responseLanguage.isNotBlank()) runCatching {
                InternetAssistant.translate(answer, responseLanguage) + "\\n\\nTranslated public-source answer; original source links are retained."
            }.getOrDefault(answer) else answer
        }
        "$PUBLIC_WEB_PREFIX\nAI Status: Inactive / Error\nAI detail: " + (lastFailure ?: "No model responded.") + "\n\n" + publicAnswer
    }

    private fun appGuideAnswer(prompt: String): String? {
        val input = prompt.substringAfterLast("User input:", prompt).lowercase().trim()
        val aboutTerms = listOf("about this app", "about app", "what is this app", "what does this app", "who owns this app", "who is the owner", "how this app works", "app ke bare", "app kya hai", "owner kaun", "is app mein kya")
        if (aboutTerms.none { input.contains(it) }) return null
        return """
Shahzad premium ek Android smart-workspace app hai. Is app ke owner Shahzad hain. Iska maqsad study, writing, code assistance, media planning, visual design aur developer workflows ko ek jagah par lana hai.

Is app mein 5 sections aur 50 tool entries ka catalogue hai:
1. Study & Writing (1–10)
2. VIP Code & Change History (11–20)
3. Media (21–30)
4. Visual Studio (31–40)
5. Developer (41–50)

SmartToolRouter user ke message ke mutabiq relevant tool suggest karta hai; user manual selection bhi kar sakta hai. Gemini AI key save ho to supported AI requests chal sakti hain. AI inactive ya unavailable ho to eligible public-topic questions ke liye public web fallback try hota hai.

Settings mein API Vault, theme aur app lock options milte hain. Media preview direct accessible MP4/stream URL par depend karta hai. Har tool fully active nahi: kuch entries abhi planning ya integration-pending state mein hain. App fake unlimited usage ka wada nahi karti.
        """.trimIndent()
    }

    private fun request(apiKey: String, model: String, prompt: String): String {
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val body = JSONObject().put("contents", JSONArray().put(
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
        )).toString()
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 35_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(response).optJSONObject("error")?.optString("message") }.getOrNull()
                throw GeminiRequestException(code, message?.takeIf { it.isNotBlank() } ?: "AI request failed (HTTP $code).")
            }
            val root = JSONObject(response)
            return root.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
                ?.optJSONObject(0)?.optString("text")
                ?.takeIf { it.isNotBlank() } ?: throw IllegalStateException("AI returned no text.")
        } finally { connection.disconnect() }
    }

    private class GeminiRequestException(val httpCode: Int, message: String) : IOException(message)
}
