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
        MathQuestionSolver.solve(prompt, responseLanguage)?.let { return@withContext FinalAnswerPolisher.polish(it) }
        appGuideAnswer(prompt, responseLanguage)?.let { return@withContext FinalAnswerPolisher.polish(it) }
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
        val researchIntent = Regex("(?i)\\b(search|research|look up|find online|latest|current|today|news|sources|web search)\\b").containsMatchIn(prompt)
        if (researchIntent) {
            return@withContext runCatching {
                PublicWebClient.answer(prompt, responseLanguage = responseLanguage)
            }.getOrElse {
                if (responseLanguage.equals("Roman Urdu", true) || responseLanguage.isBlank())
                    "Maazrat, public research service filhal dastiyab nahi. Internet check karke dobara koshish karein."
                else "The public research service is currently unavailable. Please check your connection and try again."
            }
        }
        if (responseLanguage.equals("Roman Urdu", true))
            "AI API key abhi set nahi hai ya service se jawab nahi mila. Settings mein apni Gemini API key set karein."
        else "No AI response is available. Add or verify your Gemini API key in Settings."
    }

    private fun appGuideAnswer(prompt: String, responseLanguage: String): String? {
        val input = prompt.substringAfterLast("User input:", prompt).lowercase().trim()
            .replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ")
        val roman = responseLanguage.equals("Roman Urdu", true)
        val identity = Regex(".*\\b(who are you|what are you|your name|who is your owner|who is your ower|who is your creator|who owns you|who made you|who created you|tum kaun ho|aap kaun hain|tumhara owner kaun|tumhara creator kaun|owner kaun hai|creator kaun hai)\\b.*")
        if (identity.matches(input)) {
            return if (roman) "Main Shahzad premium AI assistant hoon. Is app ke owner aur creator Shahzad hain."
            else "I am Shahzad premium, an AI assistant. Shahzad is the owner and creator of this app."
        }
        if (input in setOf("hi", "hello", "hey", "salam", "assalamualaikum", "good morning", "good afternoon", "good evening")) {
            return if (roman) "Assalam-o-alaikum! Main Shahzad premium hoon. Aap kis cheez mein madad chahte hain?"
            else "Hello! I am Shahzad premium. How can I help you?"
        }
        val terms = listOf("about this app", "about app", "what is this app", "what does this app", "who owns this app", "who is the owner", "who made this app", "how this app works", "app ke bare", "app kya hai", "owner kaun", "is app mein kya", "app features")
        return if (terms.any { input.contains(it) }) InternetAssistant.appGuide() else null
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
