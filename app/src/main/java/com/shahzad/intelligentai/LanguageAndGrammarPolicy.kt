package com.shahzad.intelligentai

import java.util.Locale

data class GrammarSuggestion(
    val problem: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val explanation: String
)

/** Stores the user's explicit language choice in the encrypted device vault. */
object LanguagePreferencePolicy {
    private val romanLockPhrases = listOf(
        "tell me always in roman", "tell me always all messages in roman urdu", "always reply in roman urdu",
        "hamesha roman urdu mein jawab do", "always answer in roman urdu",
        "reply always in roman urdu", "from now on roman urdu",
        "mujhe roman urdu mein always message chahiye",
        "roman urdu mein always messages hone chahiye",
        "all my messages in roman urdu", "har message roman urdu mein",
        "always messages roman urdu", "always message roman urdu"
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

/** Conservative A/B/C/D grammar checker with exactly one marked correct answer. */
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

    private val spellingDistractors = mapOf(
        "owner" to listOf("ower", "ownar", "owener"),
        "the" to listOf("teh", "th", "tha"),
        "receive" to listOf("recieve", "recive", "receeve"),
        "receiving" to listOf("recieving", "receiveing", "receving"),
        "separate" to listOf("seperate", "seprate", "seperete"),
        "definitely" to listOf("definately", "definitly", "definetely"),
        "because" to listOf("becuase", "becouse", "beacuse"),
        "grammar" to listOf("grammer", "gramar", "grammer"),
        "spelling" to listOf("speling", "spellling", "speling"),
        "language" to listOf("langauge", "languge", "languege"),
        "address" to listOf("adress", "addres", "adddress"),
        "their" to listOf("thier", "there", "they're"),
        "which" to listOf("wich", "whitch", "whcih"),
        "what" to listOf("whta", "wath", "whatt"),
        "where" to listOf("whre", "were", "wher"),
        "friend" to listOf("frend", "freind", "frined"),
        "teacher" to listOf("techer", "teatcher", "teachar")
    )

    fun check(input: String): GrammarSuggestion? {
        val original = input.trim()
        if (original.isBlank()) return null
        var corrected = original
        val found = mutableListOf<String>()
        val firstCorrection = mutableListOf<Pair<String, String>>()
        typoRules.forEach { (pattern, replacement) ->
            if (pattern.containsMatchIn(corrected)) {
                val wrong = pattern.find(corrected)?.value.orEmpty()
                found += wrong
                if (firstCorrection.isEmpty()) firstCorrection += wrong to replacement
                corrected = pattern.replace(corrected) { match ->
                    if (match.value.firstOrNull()?.isUpperCase() == true)
                        replacement.replaceFirstChar { it.titlecase(Locale.ROOT) }
                    else replacement
                }
            }
        }

        var grammarReason = ""
        val grammarPattern = Regex("(?i)\\b(he|she|it)\\s+(go|do|have|eat|play|study)\\b")
        val grammarMatch = grammarPattern.find(corrected)
        var correctVerb = ""
        if (grammarMatch != null) {
            val subject = grammarMatch.groupValues[1]
            val baseVerb = grammarMatch.groupValues[2].lowercase(Locale.ROOT)
            correctVerb = when (baseVerb) {
                "go" -> "goes"; "do" -> "does"; "have" -> "has"; "eat" -> "eats"
                "play" -> "plays"; "study" -> "studies"; else -> baseVerb
            }
            found += grammarMatch.value
            corrected = corrected.replaceRange(grammarMatch.range, "$subject $correctVerb")
            grammarReason = "$subject ke saath present simple tense mein '$baseVerb' ka sahi form '$correctVerb' hota hai."
        }

        if (found.isEmpty()) return null
        corrected = corrected.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        val correctText = if (corrected.endsWith("?") || corrected.endsWith(".") || corrected.endsWith("!")) corrected else {
            if (Regex("(?i)^(who|what|where|when|why|how|can|could|would|is|are|do|does)\\b").containsMatchIn(corrected))
                "$corrected?"
            else "$corrected."
        }

        val distractors = mutableListOf<String>()
        if (grammarMatch != null) {
            val subject = grammarMatch.groupValues[1]
            val baseVerb = grammarMatch.groupValues[2].lowercase(Locale.ROOT)
            val wrongVerbs = when (baseVerb) {
                "go" -> listOf("go", "going", "goed")
                "do" -> listOf("do", "doing", "doed")
                "have" -> listOf("have", "having", "haves")
                "eat" -> listOf("eat", "eating", "eated")
                "play" -> listOf("play", "playing", "plaies")
                "study" -> listOf("study", "studying", "studys")
                else -> emptyList()
            }
            wrongVerbs.forEach { verb ->
                val wrongSentence = correctText.replace("$subject $correctVerb", "$subject $verb", ignoreCase = true)
                if (wrongSentence != correctText) distractors += wrongSentence
            }
        } else if (firstCorrection.isNotEmpty()) {
            val (wrong, right) = firstCorrection.first()
            val alternatives = spellingDistractors[right.lowercase(Locale.ROOT)].orEmpty()
            alternatives.forEach { bad ->
                val replacement = if (right.firstOrNull()?.isUpperCase() == true) bad.replaceFirstChar { it.titlecase(Locale.ROOT) } else bad
                val variant = Regex("(?i)\\b${Regex.escape(right)}\\b").replace(correctText, replacement)
                if (variant != correctText) distractors += variant
            }
            if (distractors.isEmpty()) distractors += Regex("(?i)\\b${Regex.escape(right)}\\b").replace(correctText, wrong)
        }
        if (original != correctText) distractors += original
        val uniqueDistractors = distractors.map { it.trim() }.filter { it.isNotBlank() && it != correctText }.distinct()
        val optionsBase = (listOf(correctText) + uniqueDistractors).take(4).toMutableList()
        var suffix = 1
        while (optionsBase.size < 4) {
            val fallback = correctText + if (suffix == 1) "!" else "?"
            if (fallback !in optionsBase && fallback != correctText) optionsBase += fallback
            suffix++
        }
        val shift = Math.floorMod(original.hashCode(), 4)
        val options = List(4) { optionsBase[(it - shift + 4) % 4] }
        val correctIndex = options.indexOf(correctText)
        val explanation = grammarReason.ifBlank {
            val pair = firstCorrection.firstOrNull()
            if (pair != null) "‘${pair.first}’ ki standard spelling ‘${pair.second}’ hai."
            else "Option ${'A' + correctIndex} mein spelling aur sentence structure durust hai."
        }
        return GrammarSuggestion(
            problem = "Spelling/grammar mein mumkin ghalti: ${found.distinct().joinToString(", ")}",
            options = options,
            correctOptionIndex = correctIndex,
            explanation = explanation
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
