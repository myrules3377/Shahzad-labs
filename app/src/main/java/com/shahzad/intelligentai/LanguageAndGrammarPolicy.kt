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
    fun check(input: String): GrammarSuggestion? {
        val text = input.trim()
        if (text.isBlank()) return null
        if (Regex("(?i)\\bower\\b").containsMatchIn(text)) {
            val corrected = text.replace(Regex("(?i)\\bower\\b")) { match ->
                if (match.value.first().isUpperCase()) "Owner" else "owner"
            }
            val capitalized = corrected.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
            val punctuated = if (capitalized.endsWith("?") || capitalized.endsWith(".") || capitalized.endsWith("!")) capitalized else "$capitalized?"
            return GrammarSuggestion(
                "Spelling: \"ower\" ko \"owner\" hona chahiye.",
                listOf(punctuated, "Who is the owner of this app?", "Can you tell me who the owner is?", "Nothing")
            )
        }
        return null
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
