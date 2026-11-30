package com.shahzad.intelligentai

object PublicWebClient {
    fun answer(prompt: String, privacyFilterOn: Boolean = false, responseLanguage: String = ""): String {
        val raw = prompt.substringAfterLast("User input:", prompt).trim()
        if (privacyFilterOn && containsClearPrivateData(raw)) {
            throw IllegalStateException("Public web fallback paused because this message contains a credential or personal identifier. Remove that detail and ask the public topic separately.")
        }
        val query = extractPublicQuery(raw)
        if (query.isBlank()) throw IllegalStateException("Sawal ka public topic samajh nahi aaya. Topic ya main question dobara likhein.")

        val bookLike = Regex("(?i)\\b(book|books|novel|author|writer|library|textbook|isbn|gutenberg|open library|reading)\\b").containsMatchIn(query)
        val result = if (bookLike) {
            runCatching { LibraryResearchEngine.run(51, query) }.getOrNull()
                ?: runCatching { LibraryResearchEngine.run(52, query) }.getOrNull()
                ?: runCatching { InternetAssistant.getWikipediaSummary(query) }.getOrNull()
                ?: runCatching { InternetAssistant.quickFacts(query) }.getOrNull()
        } else {
            runCatching { InternetAssistant.getWikipediaSummary(query) }.getOrNull()
                ?: runCatching { InternetAssistant.quickFacts(query) }.getOrNull()
                ?: runCatching { LibraryResearchEngine.run(51, query) }.getOrNull()
        } ?: throw IllegalStateException("Public sources abhi respond nahi kar rahe. Internet check karke dobara try karein.")

        val translatedResult = if (responseLanguage.isBlank()) result else runCatching {
            LanguageToolEngine.verifyAndRewrite(result, responseLanguage)
        }.getOrDefault(result)
        val finalResult = InternetAssistant.structured(translatedResult, query)
        val detected = InternetAssistant.detectLanguage(raw)
        val followUps = InternetAssistant.followUps(query).joinToString("\n") { "• " + it }
        return buildString {
            append("AI Status: Inactive\n")
            append("Source Status: Public Web • Wikipedia / DuckDuckGo / Public Library\n")
            append("Language detected: " + detected + "\n")
            append("Public topic searched: " + query + "\n\n")
            append("Answer from public sources\n")
            append(finalResult)
            append("\n\nSuggested follow-up questions\n")
            append(followUps)
            append("\n\nSource note: Public summaries and catalogue records may be incomplete; verify important information at the cited source.")
        }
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