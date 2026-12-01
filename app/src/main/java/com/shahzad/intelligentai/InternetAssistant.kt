package com.shahzad.intelligentai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object InternetAssistant {
    private val languageNames = mapOf("en" to "English", "ur" to "Urdu", "hi" to "Hindi", "ar" to "Arabic", "es" to "Spanish", "fr" to "French")

    fun detectLanguage(text: String): String {
        return when {
            Regex("[\\u0600-\\u06FF]").containsMatchIn(text) -> "ur"
            Regex("[\\u0900-\\u097F]").containsMatchIn(text) -> "hi"
            Regex("(?i)\\b(aur|hai|hain|kya|kaise|mujhe|aap|mein|nahi|karna|batao)\\b").containsMatchIn(text) -> "roman-ur"
            else -> "en"
        }
    }

    fun cleanQuery(text: String): String = text.trim()
        .replace(Regex("(?i)^(what is meant by|what do you mean by|meaning of|please|kindly|can you|could you|tell me|explain|what is|who is|define)\\s+"), "")
        .replace(Regex("\\s+"), " ").trim().take(240)

    fun followUps(topic: String): List<String> {
        val t = topic.take(70)
        return listOf("What is the main idea of $t?", "Can you give a simple real-life example?", "What are the key benefits and limitations?", "How can a beginner learn more about it?")
    }

    fun structured(answer: String, topic: String): String {
        if (answer.contains("Step-by-step") || answer.length < 180) return answer
        return "Overview\n$answer\n\nHow to understand it\n1. Identify the main concept.\n2. Check the source and context.\n3. Compare important details before relying on it.\n\nExample\nUse a familiar everyday situation related to $topic to test whether the explanation makes sense."
    }

    fun translate(text: String, target: String): String {
        val romanTarget = target.equals("roman urdu", true)
        val code = when {
            romanTarget -> "ur";
            target.equals("english", true) -> "en"; target.equals("urdu", true) -> "ur"; target.equals("hindi", true) -> "hi";
            target.equals("spanish", true) -> "es"; target.equals("french", true) -> "fr"; target.equals("arabic", true) -> "ar";
            else -> throw IllegalArgumentException("Supported languages: Roman Urdu, English, Urdu, Hindi, Spanish, French and Arabic.")
        }
        val source = detectLanguage(text).let { if (it == "roman-ur") "ur" else it }
        val q = URLEncoder.encode(text.take(450), "UTF-8")
        val json = JSONObject(get("https://api.mymemory.translated.net/get?q=$q&langpair=$source|$code"))
        val translated = json.optJSONObject("responseData")?.optString("translatedText").orEmpty()
        if (translated.isBlank()) throw IllegalStateException("Free translation service ne result nahi diya. Thori dair baad try karein.")
        return if (romanTarget) romanizeUrdu(translated) else translated
    }

    /** Best-effort Urdu-script transliteration; spelling variants are normal and should be reviewed. */
    fun romanizeUrdu(value: String): String {
        val map = mapOf(
            "ا" to "a", "آ" to "aa", "ب" to "b", "پ" to "p", "ت" to "t", "ٹ" to "t", "ث" to "s",
            "ج" to "j", "چ" to "ch", "ح" to "h", "خ" to "kh", "د" to "d", "ڈ" to "d", "ذ" to "z",
            "ر" to "r", "ڑ" to "r", "ز" to "z", "ژ" to "zh", "س" to "s", "ش" to "sh", "ص" to "s",
            "ض" to "z", "ط" to "t", "ظ" to "z", "ع" to "", "غ" to "gh", "ف" to "f", "ق" to "q",
            "ک" to "k", "گ" to "g", "ل" to "l", "م" to "m", "ن" to "n", "ں" to "n", "و" to "w",
            "ہ" to "h", "ھ" to "h", "ء" to "", "ی" to "i", "ے" to "e", "ئ" to "e", "۔" to ".", "،" to ","
        )
        return value.map { ch -> map[ch.toString()] ?: ch.toString() }.joinToString("")
            .replace(Regex("\\s+"), " ").trim()
    }

    fun appGuide(): String = """
Shahzad premium ek Android smart-workspace app hai. Is app ke owner Shahzad hain. Iska maqsad study, writing, code, media, visual aur workflow madad ko ek jagah rakhna hai. Ismein 6 sections aur 80 tool entries hain:
1. Study & Writing (1–10)
2. Code & Change History (11–20)
3. Media (21–30)
4. Visual Studio (31–40)
5. Developer & Workflow (41–50)
6. Library, Research & Deep Analysis (51–80), jisme private saved study files, PDF chunk lookup, research planning aur AI-assisted analysis shamil hain.

SmartToolRouter relevant tool suggest karta hai aur manual selection bhi available hai. Gemini key save ho to supported AI requests chalti hain; AI unavailable ho to eligible public questions ke liye public web fallback try hota hai. Kuch tools ke adapters abhi pending ho sakte hain; status ko Active tabhi samjhein jab service verify ho.
    """.trimIndent()

    fun getWikipediaSummary(topic: String): String? {
        val cleaned = cleanQuery(topic)
        val direct = runCatching {
            val slug = URLEncoder.encode(cleaned, "UTF-8").replace("+", "%20")
            val json = JSONObject(get("https://en.wikipedia.org/api/rest_v1/page/summary/$slug"))
            val extract = json.optString("extract").trim()
            val title = json.optString("title", cleaned)
            val page = json.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()
            extract.takeIf { it.isNotBlank() }?.let { "$title\n$it\nSource: ${page.ifBlank { "https://en.wikipedia.org/wiki/$slug" }}" }
        }.getOrNull()
        if (direct != null) return direct
        val q = URLEncoder.encode(cleaned, "UTF-8")
        val search = JSONObject(get("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$q&srlimit=1&format=json"))
        val title = search.optJSONObject("query")?.optJSONArray("search")?.optJSONObject(0)?.optString("title").orEmpty()
        if (title.isBlank()) return null
        val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
        val json = JSONObject(get("https://en.wikipedia.org/api/rest_v1/page/summary/$slug"))
        val extract = json.optString("extract").trim()
        val page = json.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()
        return extract.takeIf { it.isNotBlank() }?.let { "$title\n$it\nSource: $page" }
    }
    fun quickFacts(topic: String): String? {
        val q = URLEncoder.encode(cleanQuery(topic), "UTF-8")
        val json = JSONObject(get("https://api.duckduckgo.com/?q=$q&format=json&no_html=1&skip_disambig=1"))
        val abstract = json.optString("AbstractText").trim()
        if (abstract.isNotBlank()) return abstract + "\nSource: " + json.optString("AbstractURL")
        val topics = json.optJSONArray("RelatedTopics") ?: return null
        for (i in 0 until topics.length()) {
            val item = topics.optJSONObject(i) ?: continue
            val line = item.optString("Text").trim()
            val link = item.optString("FirstURL").trim()
            if (line.isNotBlank() && link.startsWith("https://")) return "$line\nSource: $link"
        }
        return null
    }

    private fun get(address: String): String {
        var last: Exception? = null
        repeat(1) {
            try {
                val c = (URL(address).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"; connectTimeout = 3_500; readTimeout = 5_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "ShahzadPremium/1.0 (public educational lookup)")
                }
                try {
                    val status = c.responseCode
                    if (status !in 200..299) throw IllegalStateException("Public source HTTP $status")
                    return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally { c.disconnect() }
            } catch (e: Exception) {
                last = e
                // No long retry loop: caller moves to the next source or local knowledge.
            }
        }
        throw IllegalStateException("Public internet source unavailable after retries: ${last?.message ?: "network error"}")
    }
}
