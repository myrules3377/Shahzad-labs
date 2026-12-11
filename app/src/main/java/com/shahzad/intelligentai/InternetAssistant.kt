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
     * Translation is intentionally not sent to a third-party endpoint in API-free mode.
     * A real offline translation model must be bundled before this capability can be
     * advertised as available without an AI provider.
     */
    fun translate(text: String, target: String): String {
        if (text.isBlank()) return text
        val detected = detectLanguage(text)
        val targetCode = when (target.trim().lowercase()) {
            "roman urdu" -> "roman-ur"
            "urdu" -> "ur"
            "english" -> "en"
            "hindi" -> "hi"
            "arabic" -> "ar"
            "spanish" -> "es"
            "french" -> "fr"
            else -> throw IllegalArgumentException("Supported languages: Roman Urdu, English, Urdu, Hindi, Spanish, French and Arabic.")
        }
        if (detected == targetCode) return text
        throw IllegalStateException("Offline translation model is not installed. No external translation API was contacted.")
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
}
