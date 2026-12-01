package com.shahzad.intelligentai

import java.util.Locale

data class GrammarSuggestion(
    val problem: String,
    val options: List<String>
)

/** Stores the user's explicit language choice in the encrypted device vault. */
object LanguagePreferencePolicy {
    private val romanLockPhrases = listOf(
        "tell me always in roman", "tell me always all messages in roman urdu", "always reply in roman urdu",
        "hamesha roman urdu mein jawab do", "always answer in roman urdu",
        "reply always in roman urdu", "from now on roman urdu"
    )

    fun captureInstruction(input: String, vault: SecureVault): String? {
        val normalized = input.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        val broadRomanLock = normalized.contains("roman urdu") && (normalized.contains("always") || normalized.contains("all messages") || normalized.contains("hamesha"))
        if (romanLockPhrases.any { normalized.contains(it) } || broadRomanLock) {
            vault.put("chat_language", "Roman Urdu")
            vault.put("roman_urdu_lock", "true")
            return "Roman Urdu"
        }
        val explicitEnglish = listOf(
            "now reply in english", "from now on reply in english", "always reply in english", "tell me always in english",
            "ab english mein jawab do", "switch to english", "reply in english now"
        ).any { normalized.contains(it) }
        if (explicitEnglish) {
            vault.put("roman_urdu_lock", "false")
            vault.put("chat_language", "English")
            return "English"
        }
        val detected = LanguageToolEngine.detectCommand(input) ?: return null
        if (vault.get("roman_urdu_lock") == "true") return "Roman Urdu"
        vault.put("chat_language", detected)
        return detected
    }

    fun effectiveLanguage(vault: SecureVault): String =
        if (vault.get("roman_urdu_lock") == "true") "Roman Urdu"
        else vault.get("chat_language").orEmpty()
}

/** Conservative input checker: only offer suggestions for high-confidence, common mistakes. */
object InputSpellingGrammarChecker {
    private val typoRules = listOf(
        Regex("(?i)\\bower\\b") to "owner",
        Regex("(?i)\\bteh\\b") to "the",
        Regex("(?i)\\breceiveing\\b") to "receiving",
        Regex("(?i)\\brecie[ev]e\\b") to "receive",
        Regex("(?i)\\brecieve\\b") to "receive",
        Regex("(?i)\\bseperate\\b") to "separate",
        Regex("(?i)\\bdefinately\\b") to "definitely",
        Regex("(?i)\\bbecaus[e]?e\\b") to "because",
        Regex("(?i)\\bgrammer\\b") to "grammar",
        Regex("(?i)\\bspeling\\b") to "spelling",
        Regex("(?i)\\blangauge\\b") to "language",
        Regex("(?i)\\badress\\b") to "address",
        Regex("(?i)\\bthier\\b") to "their",
        Regex("(?i)\\bwich\\b") to "which",
        Regex("(?i)\\bwhta\\b") to "what",
        Regex("(?i)\\bwhre\\b") to "where",
        Regex("(?i)\\bfrend\\b") to "friend",
        Regex("(?i)\\btecher\\b") to "teacher"
    )

    fun check(input: String): GrammarSuggestion? {
        val original = input.trim()
        if (original.isBlank()) return null
        var corrected = original
        val found = mutableListOf<String>()
        typoRules.forEach { (pattern, replacement) ->
            if (pattern.containsMatchIn(corrected)) {
                found += pattern.find(corrected)?.value.orEmpty()
                corrected = pattern.replace(corrected) { match ->
                    if (match.value.firstOrNull()?.isUpperCase() == true)
                        replacement.replaceFirstChar { it.titlecase(Locale.ROOT) }
                    else replacement
                }
            }
        }

        val grammarPattern = Regex("(?i)\\b(he|she|it)\\s+(go|do|have|eat|play|study)\\b")
        val grammarMatch = grammarPattern.find(corrected)
        if (grammarMatch != null) {
            val verb = when (grammarMatch.groupValues[2].lowercase(Locale.ROOT)) {
                "go" -> "goes"
                "do" -> "does"
                "have" -> "has"
                "eat" -> "eats"
                "play" -> "plays"
                "study" -> "studies"
                else -> grammarMatch.groupValues[2]
            }
            found += grammarMatch.value
            corrected = corrected.replaceRange(grammarMatch.range, "${grammarMatch.groupValues[1]} $verb")
        }

        if (found.isEmpty()) return null
        corrected = corrected.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        val punctuated = if (corrected.endsWith("?") || corrected.endsWith(".") || corrected.endsWith("!")) corrected else {
            if (Regex("(?i)^(who|what|where|when|why|how|can|could|would|is|are|do|does)\\b").containsMatchIn(corrected))
                "$corrected?"
            else "$corrected."
        }
        val natural = when {
            corrected.contains("who is your owner", true) || corrected.contains("who is your creator", true) ->
                "Can you tell me who owns this app?"
            corrected.contains("solve", true) -> "Please solve this and explain the steps."
            corrected.contains("explain", true) -> "Please explain this clearly."
            else -> punctuated
        }
        val options = listOf(punctuated, corrected, natural).distinct().let { list ->
            (list + List(3 - list.size) { punctuated }).take(3) + "Nothing"
        }
        return GrammarSuggestion(
            "Spelling/grammar: ${found.distinct().joinToString(", ")} — in lafzon ya jumlay ko durust kiya gaya hai.",
            options
        )
    }
}

/** Last-stage formatting cleanup. Converts escaped newline text into actual line breaks. */
object FinalAnswerPolisher {
    fun polish(raw: String): String {
        return raw.replace("\\\\n", "\n")
            .replace("\\r\\n", "\n")
            .replace("\\n", "\n")
            .replace("\\r", "\n")
            .replace(Regex("[ \\t]+\\n"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
