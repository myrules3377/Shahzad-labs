package com.shahzad.intelligentai

object PublicWebClient {
    internal fun canSearchPublicly(raw: String): Boolean {
        // Extracted attachments stay on-device; never send their text to public search.
        val containsAttachmentPayload = raw.contains("Attached content:", ignoreCase = true) ||
            raw.contains("Extracted file text:", ignoreCase = true)
        return !containsAttachmentPayload && !containsClearPrivateData(raw)
    }

    fun answer(prompt: String, privacyFilterOn: Boolean = false, responseLanguage: String = ""): String {
        val raw = QuestionText.extract(prompt)
        if (privacyFilterOn && !canSearchPublicly(raw)) {
            throw IllegalStateException("Public web lookup is not suitable for this private input.")
        }
        return BrainAnswerPipeline.answer(raw, responseLanguage)
    }

    private fun containsClearPrivateData(raw: String): Boolean {
        if (raw.isBlank()) return false
        val credentialLabel = Regex("(?i)\\b(password|passcode|pin|api[_ -]?key|access[_ -]?token|refresh[_ -]?token|client[_ -]?secret|private[_ -]?key|secret|authorization)\\b\\s*(?:is|=|:|：)\\s*\\S+")
        val labelledIdentity = Regex("(?i)\\b(my\\s+)?(email(?:\\s+address)?|phone(?:\\s+number)?|mobile(?:\\s+number)?|cnic|national\\s+id|passport(?:\\s+number)?|home\\s+address)\\b\\s*(?:is|=|:|：)\\s*[^\\n,;]{3,}")
        val email = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE)
        val obviousToken = Regex("(?i)\\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{25,}|sk-[A-Za-z0-9_-]{20,}|eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,})")
        val labelledId = Regex("(?i)\\b(cnic|national\\s+id|passport|account\\s+number|card\\s+number)\\b\\s*(?:is|=|:|#)?\\s*[A-Z0-9-]{6,}")
        return credentialLabel.containsMatchIn(raw) || labelledIdentity.containsMatchIn(raw) ||
            email.containsMatchIn(raw) || obviousToken.containsMatchIn(raw) || labelledId.containsMatchIn(raw)
    }

    private fun extractPublicQuery(raw: String): String {
        val normalized = raw.replace(Regex("(?s)\\x60\\x60\\x60.*?\\x60\\x60\\x60"), " ")
            .replace(Regex("(?m)^\\s*(?:please|kindly)\\s+"), "")
            .replace(Regex("[\\t ]+"), " ").trim()
        val lines = normalized.split(Regex("[\\r\\n]+|(?<=\\?)\\s+"))
            .map { it.trim().replace(Regex("^[•*\\-]+\\s*"), "") }
            .filter { it.isNotBlank() }
        val candidates = lines.filter { line ->
            line.contains("?") || Regex("(?i)^(what|who|when|where|why|how|which|explain|define|describe|compare|solve|find|tell me|can you|could you|kya|kaun|kab|kahan|kyun|kaise|samjhao|batao)\\b").containsMatchIn(line)
        }
        val selected = if (candidates.isNotEmpty()) candidates else lines
        val cleaned = selected.joinToString(" ").replace(Regex("\\s+"), " ").trim()
            .replace(Regex("(?i)\\b(please explain|please tell me|can you explain|could you explain|tell me about)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return InternetAssistant.cleanQuery(cleaned).take(240)
    }
}