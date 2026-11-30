package com.shahzad.intelligentai
object PrivacyFilter {
    fun enabled(vault: SecureVault): Boolean = vault.get("privacy_filter_enabled") == "true"
    fun needsConfirmation(text: String): Boolean {
        if (text.isBlank()) return false
        val patterns = listOf(
            Regex("(?i)\\b(password|passcode|pin|api[_ -]?key|access[_ -]?token|refresh[_ -]?token|client[_ -]?secret|private[_ -]?key|authorization)\\b\\s*(?:is|=|:|：)\\s*\\S+"),
            Regex("(?i)\\b(my\\s+)?(email(?:\\s+address)?|phone(?:\\s+number)?|mobile(?:\\s+number)?|cnic|national\\s+id|passport(?:\\s+number)?|home\\s+address)\\b\\s*(?:is|=|:|：)\\s*[^\\n,;]{3,}"),
            Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE),
            Regex("(?i)\\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{25,}|sk-[A-Za-z0-9_-]{20,})"),
            Regex("(?i)\\b(cnic|national\\s+id|passport|account\\s+number|card\\s+number)\\b\\s*(?:is|=|:|#)?\\s*[A-Z0-9-]{6,}")
        )
        return patterns.any { it.containsMatchIn(text) }
    }
}