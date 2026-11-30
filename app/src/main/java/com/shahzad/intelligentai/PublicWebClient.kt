package com.shahzad.intelligentai

/** Public unauthenticated lookups. Only short public-topic queries are sent; private text is rejected. */
object PublicWebClient {
    fun answer(prompt: String): String {
        val raw = prompt.substringAfterLast("User input:", prompt).trim()
        val query = InternetAssistant.cleanQuery(raw)
        if (!isSafePublicQuery(raw)) throw IllegalStateException(
            "Public web fallback skipped: this request may contain private or long user-supplied content, so it was not sent to a public search service."
        )
        val result = runCatching { InternetAssistant.getWikipediaSummary(query) }.getOrNull()
            ?: runCatching { InternetAssistant.quickFacts(query) }.getOrNull()
            ?: throw IllegalStateException("No public source responded. Check internet and try again.")
        val detected = InternetAssistant.detectLanguage(raw)
        val followUps = InternetAssistant.followUps(query).joinToString("\n") { "• $it" }
        return buildString {
            append("AI Status: Inactive / Error\n")
            append("Source Status: Public Web • Wikipedia / DuckDuckGo\n")
            append("Language detected: $detected\n\n")
            append("Structured public-source explanation\n")
            append(InternetAssistant.structured(result, query))
            append("\n\nSuggested follow-up questions\n")
            append(followUps)
            append("\n\nSource note: Public summaries can be incomplete; verify important information at the cited source.")
        }
    }

    private fun isSafePublicQuery(raw: String): Boolean {
        if (raw.isBlank() || raw.length > 140 || raw.contains('\n')) return false
        val privatePattern = Regex("(?i)\\b(my|i am|i'm|my name|email|password|token|secret|api key|address|phone|pin|account|private|confidential)\\b")
        if (privatePattern.containsMatchIn(raw) ||
            Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE).containsMatchIn(raw)) return false
        return true
    }
}
