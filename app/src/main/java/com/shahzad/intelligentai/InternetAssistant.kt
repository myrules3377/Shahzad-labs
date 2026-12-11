package com.shahzad.intelligentai

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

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
        .replace(Regex("(?i)\\bwhat['’]s\\b"), "what is")
        .replace(Regex("(?i)\\bwhats\\b"), "what is")
        .replace(Regex("(?i)^(what is meant by|what do you mean by|meaning of|please|kindly|can you|could you|tell me|explain|what is|who is|define)\\s+"), "")
        .replace(Regex("[?.!,;:]+$"), "")
        .replace(Regex("(?i)\\s+(kya hai|kya hota hai|kya hoti hai|kaun hai|kaise hai|kahan hai)$"), "")
        .replace(Regex("(?i)^(kya hai|kya hota hai|kya hoti hai|kaun hai)\\s+"), "")
        .replace(Regex("\\s+"), " ").trim().take(240)

    fun followUps(topic: String): List<String> {
        val t = topic.take(70)
        return listOf("What is the main idea of $t?", "Can you give a simple real-life example?", "What are the key benefits and limitations?", "How can a beginner learn more about it?")
    }

    fun structured(answer: String, topic: String): String {
        if (answer.contains("Step-by-step") || answer.length < 180) return answer
        return "Overview\n$answer\n\nHow to understand it\n1. Identify the main concept.\n2. Check the source and context.\n3. Compare important details before relying on it.\n\nExample\nUse a familiar everyday situation related to $topic to test whether the explanation makes sense."
    }

    /**
     * Translates the complete message. MyMemory accepts up to 450 characters per
     * query, so long messages are split at whitespace boundaries and reassembled
     * with their original separators. A failed chunk fails the whole operation;
     * callers can then keep the original message unchanged.
     */
    fun translate(text: String, target: String): String {
        if (text.isBlank()) return text
        val chunks = splitTranslationChunks(text, 450)
        return buildString {
            chunks.forEachIndexed { index, chunk ->
                try {
                    append(translateChunk(chunk.first, target))
                    append(chunk.second)
                } catch (error: Exception) {
                    throw IllegalStateException(
                        "Translation chunk ${index + 1}/${chunks.size} fail hua: ${error.message ?: "network error"}",
                        error
                    )
                }
            }
        }
    }

    private fun splitTranslationChunks(text: String, maxChars: Int): List<Pair<String, String>> {
        require(maxChars in 1..450) { "Translation chunk size 1 se 450 characters ke darmiyan honi chahiye." }
        val chunks = mutableListOf<Pair<String, String>>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + maxChars, text.length)
            if (end < text.length) {
                var boundary = -1
                for (index in end - 1 downTo start) {
                    if (text[index].isWhitespace()) {
                        boundary = index
                        break
                    }
                }
                if (boundary > start) end = boundary
                if (end > start && end < text.length &&
                    Character.isHighSurrogate(text[end - 1]) &&
                    Character.isLowSurrogate(text[end])
                ) {
                    end--
                }
            }
            if (end <= start) end = minOf(start + maxChars, text.length)
            var separatorEnd = end
            while (separatorEnd < text.length && text[separatorEnd].isWhitespace()) separatorEnd++
            chunks += text.substring(start, end) to text.substring(end, separatorEnd)
            start = separatorEnd
        }
        return chunks
    }

    private fun translateChunk(text: String, target: String): String {
        if (text.isBlank()) return text
        val romanTarget = target.equals("roman urdu", true)
        val code = when {
            romanTarget -> "ur"
            target.equals("english", true) -> "en"
            target.equals("urdu", true) -> "ur"
            target.equals("hindi", true) -> "hi"
            target.equals("spanish", true) -> "es"
            target.equals("french", true) -> "fr"
            target.equals("arabic", true) -> "ar"
            else -> throw IllegalArgumentException("Supported languages: Roman Urdu, English, Urdu, Hindi, Spanish, French and Arabic.")
        }
        val source = detectLanguage(text).let { if (it == "roman-ur") "ur" else it }
        val q = URLEncoder.encode(text, "UTF-8")
        val json = JSONObject(get("https://api.mymemory.translated.net/get?q=$q&langpair=$source|$code"))
        val responseStatus = json.optInt("responseStatus", 200)
        if (responseStatus != 200) {
            throw IllegalStateException(json.optString("responseDetails").ifBlank { "Translation provider ne request reject kar di (HTTP/API status $responseStatus)." })
        }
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

    fun appGuide(): String {
        val sectionLines = ToolRegistry.sections.mapNotNull { section ->
            val numbers = ToolRegistry.allTools
                .filter { it.sectionId == section.id }
                .map { it.number }
                .distinct()
                .sorted()
            if (numbers.isEmpty()) return@mapNotNull null
            val ranges = mutableListOf<String>()
            var first = numbers.first()
            var last = first
            for (number in numbers.drop(1)) {
                if (number == last + 1) {
                    last = number
                } else {
                    ranges += if (first == last) "$first" else "$first–$last"
                    first = number
                    last = number
                }
            }
            ranges += if (first == last) "$first" else "$first–$last"
            "${section.title} (${ranges.joinToString(", ")})"
        }
        return """
Shahzad premium ek Android smart-workspace app hai. Is app ke owner aur creator Shahzad hain. Iska maqsad study, writing, code, media, visual aur workflow madad ko ek jagah rakhna hai. Ismein ${ToolRegistry.sections.size} sections aur ${ToolRegistry.allTools.size} tool entries hain:
${sectionLines.mapIndexed { index, line -> "${index + 1}. $line" }.joinToString("\n")}

SmartToolRouter relevant tool suggest karta hai aur manual selection bhi available hai. Admin-managed AI providers configure hon to text requests secure Worker gateway se Gemini → Groq → Cloudflare Workers AI fallback use karti hain. Image/file analysis ke liye supported local Gemini configuration abhi bhi use ho sakti hai; keys ko APK mein hard-code nahi kiya jata. Kuch tools ke adapters abhi pending ho sakte hain; status ko Active tabhi samjhein jab service verify ho.
        """.trimIndent()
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
        throw IllegalStateException("Public internet source unavailable: ${last?.message ?: "network error"}")
    }
}
