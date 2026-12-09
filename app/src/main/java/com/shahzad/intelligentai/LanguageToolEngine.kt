package com.shahzad.intelligentai
object LanguageToolEngine {
    private val supportedLanguages = mapOf(
        "roman urdu" to "Roman Urdu",
        "english" to "English",
        "urdu" to "Urdu",
        "hindi" to "Hindi",
        "arabic" to "Arabic",
        "spanish" to "Spanish",
        "french" to "French"
    )

    fun canonicalLanguage(value: String): String? = supportedLanguages[value.trim().lowercase()]

    fun detectCommand(text: String): String? {
        val match = Regex("(?i)(?:(?:always\\s+(?:talk|reply|respond|speak)(?:ing)?(?:\\s+with me)?|from now on\\s+(?:talk|reply|respond|speak))(?:\\s+in)?|(?:switch\\s+to|change\\s+to|reply\\s+in|answer\\s+in))\\s+(roman urdu|urdu|english|hindi|arabic|spanish|french)").find(text.trim())
        return match?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.lowercase()
    }
    fun setActiveLanguage(vault: SecureVault, language: String): String {
        val canonical = canonicalLanguage(language)
            ?: throw IllegalArgumentException("Supported languages: Roman Urdu, English, Urdu, Hindi, Arabic, Spanish and French.")
        vault.put("roman_urdu_lock", "false")
        vault.put("chat_language", canonical)
        return "Chat language saved: $canonical"
    }
    fun translate(text: String, target: String): String = InternetAssistant.translate(text, target)
    fun verifyAndRewrite(text: String, target: String): String {
        if (target.isBlank() || target.equals("auto-detect", true)) return text
        val detected = InternetAssistant.detectLanguage(text)
        val targetCode = when (target.lowercase()) {
            "roman urdu" -> "roman-ur"; "urdu" -> "ur"; "hindi" -> "hi"; "english" -> "en"; else -> target.lowercase()
        }
        return if (detected == targetCode) text else translate(text, target)
    }
    fun polish(text: String): String = text.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\\n\\n").trim()
    fun run(number: Int, input: String, vault: SecureVault): String = when (number) {
        81 -> detectCommand(input)?.let { setActiveLanguage(vault, it) } ?: "Language command not recognized. Example: always reply in Roman Urdu."
        82 -> "Active reply language: " + (vault.get("chat_language")?.ifBlank { null } ?: "Auto-detect")
        83 -> translate(input, vault.get("chat_language").orEmpty().ifBlank { "English" })
        84 -> {
            val target = vault.get("chat_language").orEmpty()
            if (target.isBlank()) "No fixed target language is saved." else verifyAndRewrite(input, target)
        }
        85 -> polish(input)
        else -> throw IllegalArgumentException("Unknown language tool: $number")
    }
}