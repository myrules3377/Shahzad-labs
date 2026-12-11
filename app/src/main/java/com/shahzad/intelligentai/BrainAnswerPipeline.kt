package com.shahzad.intelligentai

import java.util.Locale

/**
 * Live-web-first coordinator used only after every configured AI model fails.
 * It prefers retrieved public-web evidence, but may use a clearly labelled built-in
 * knowledge fallback for stable facts when live sources are unavailable.
 * It never claims that an unavailable source was checked.
 */
object BrainAnswerPipeline {
    private data class Source(
        val title: String,
        val text: String,
        val url: String,
        val sourceType: String = ""
    )

    fun answer(rawPrompt: String, responseLanguage: String = ""): String {
        val question = QuestionText.extract(rawPrompt).trim()
        if (question.isBlank()) return unavailable(responseLanguage)

        // Brain stage 1: identify the user's real subject and avoid leaking private inputs.
        val query = InternetAssistant.cleanQuery(question).take(200)
        if (query.isBlank()) return offlineOrUnavailable(question, responseLanguage)
        if (!PublicWebClient.canSearchPublicly(question)) {
            // Sensitive input must never be sent to public search. Internet mode has
            // no offline knowledge fallback, so report that live research was blocked.
            return privacyBlocked(responseLanguage)
        }

        // Brain stage 2-3: collect two independent public-source candidates.
        val candidates = PublicHtmlSearch.search(query, maxResults = AdvancedResearchPolicy.NORMAL_MAX_SOURCES).map { page ->
            Source(
                title = page.title,
                text = listOf(page.snippet, page.extract).filter { it.isNotBlank() }.joinToString(" "),
                url = page.url
            )
        }.distinctBy { it.url }

        // Reject unrelated pages and only summarize facts present in the retrieved sources.
        val relevant = candidates.filter { isRelevant(query, it) }
        if (relevant.isEmpty()) return offlineKnowledgeFallback(question, responseLanguage)
            ?: offlineOrUnavailable(question, responseLanguage)

        val answer = buildString {
            append(relevant.first().title.ifBlank { query })
            relevant.take(AdvancedResearchPolicy.CUSTOM_MAX_SOURCES).forEachIndexed { index, source ->
                val sentences = source.text
                    .split(Regex("(?<=[.!?])\\s+|\n+"))
                    .map { it.trim() }
                    .filter { it.length > 18 && !it.startsWith("Source:", true) }
                    .distinct()
                    .take(if (index == 0) 5 else 3)
                append(if (index == 0) "\n" else "\n\nCross-check: ")
                if (index > 0) append(source.title.ifBlank { source.url }).append(" — ")
                append(sentences.joinToString(" ").ifBlank { source.text.take(700) })
            }
            append("\n\nSources checked:")
            relevant.take(AdvancedResearchPolicy.CUSTOM_MAX_SOURCES).forEach { source ->
                if (source.url.isNotBlank()) append("\n- ").append(source.title).append(": ").append(source.url)
            }
            append("\n\nNote: Yeh jawab available public HTML sources par mabni hai; source ki date aur context ko zaroor check karein.")
        }.trim()

        return localize(answer, responseLanguage)
    }

    /** Use a clearly labelled built-in fallback for supported stable facts when offline. */
    fun answerOffline(rawPrompt: String, responseLanguage: String = ""): String {
        val question = QuestionText.extract(rawPrompt).trim()
        if (question.isBlank()) return unavailable(responseLanguage)
        if (!PublicWebClient.canSearchPublicly(question)) return privacyBlocked(responseLanguage)
        return offlineKnowledgeFallback(question, responseLanguage)
            ?: offlineOrUnavailable(question, responseLanguage)
    }

    /** Summarize evidence already retrieved by HybridResearchEngine without calling an AI provider. */
    fun answerFromSources(
        rawPrompt: String,
        sources: List<ResearchSource>,
        responseLanguage: String = ""
    ): String {
        val question = QuestionText.extract(rawPrompt).trim()
        if (question.isBlank()) return unavailable(responseLanguage)
        if (!PublicWebClient.canSearchPublicly(question)) return privacyBlocked(responseLanguage)
        val query = InternetAssistant.cleanQuery(question).take(200)
        if (query.isBlank()) return offlineKnowledgeFallback(question, responseLanguage)
            ?: offlineOrUnavailable(question, responseLanguage)

        // Keep only pages with evidence related to the actual question, then deduplicate
        // by URL. The research engine already deduplicates hosts before this stage.
        val candidates = sources.map { source ->
            Source(source.title, source.excerpt, source.location, source.sourceType)
        }.distinctBy { it.url }
        val relevant = candidates.filter { isRelevant(query, it) }
        if (relevant.isEmpty()) return offlineKnowledgeFallback(question, responseLanguage)
            ?: offlineOrUnavailable(question, responseLanguage)

        val stop = setOf(
            "what", "when", "where", "which", "who", "why", "how", "does", "mean", "means", "meaning", "meant",
            "about", "explain", "define", "please", "tell", "give", "with", "from", "into",
            "that", "this", "the", "and", "for", "kya", "kaise", "kahan", "kyun", "batao",
            "samjhao", "hai", "hain", "aur", "mein", "ka", "ki", "ke"
        )
        val terms = Regex("[a-z0-9]{3,}").findAll(query.lowercase(Locale.ROOT))
            .map { it.value }.filterNot { it in stop }.distinct().toList()

        data class EvidenceSentence(val sourceIndex: Int, val text: String, val score: Int)
        val perSource = relevant.mapIndexed { index, source ->
            val sentences = source.text
                .split(Regex("(?<=[.!?])\\s+|\\n+"))
                .map { it.replace(Regex("\\s+"), " ").trim() }
                .filter { it.length in 35..650 && !it.startsWith("Source:", true) }
                .distinctBy { it.lowercase(Locale.ROOT) }
            sentences.map { sentence ->
                val normalized = sentence.lowercase(Locale.ROOT)
                val score = terms.count { normalized.contains(it) } * 3 +
                    source.title.lowercase(Locale.ROOT).let { title -> terms.count { title.contains(it) } * 2 }
                EvidenceSentence(index, sentence, score)
            }
        }
        val selected = perSource.flatten()
            .distinctBy { it.text.lowercase(Locale.ROOT) }
            .sortedWith(compareByDescending<EvidenceSentence> { it.score }.thenBy { it.sourceIndex })
            .groupBy { it.sourceIndex }
            .flatMap { (_, items) -> items.take(2) }
            .take(18)

        val answer = buildString {
        val summaryOnlyCount = relevant.count { it.sourceType == "public-web-search-snippet" }
        val verifiedPageCount = relevant.count { it.sourceType == "public-web-verified" }
        val otherSourceCount = (relevant.size - summaryOnlyCount - verifiedPageCount).coerceAtLeast(0)
        val answer = buildString {
            append("Research summary for: ").append(query)
            append("\n\nEvidence items: ").append(relevant.size)
            append(". Full pages verified: ").append(verifiedPageCount)
            append("; search-provider summaries: ").append(summaryOnlyCount)
            if (otherSourceCount > 0) append("; other source entries: ").append(otherSourceCount)
            append(".")
            append("\n\nMain information:")
            if (selected.isNotEmpty()) {
                selected.forEach { evidence ->
                    append("\n- ").append(evidence.text)
                        .append(" [W").append(evidence.sourceIndex + 1).append("]")
                }
            } else {
                // Search summaries can be one short sentence; do not discard them merely
                // because they are shorter than the full-page sentence threshold.
                relevant.forEachIndexed { index, source ->
                    val excerpt = source.text.replace(Regex("\\s+"), " ").trim().take(650)
                    if (excerpt.isNotBlank()) append("\n- ").append(excerpt).append(" [W").append(index + 1).append("]")
                }
            }
            if (relevant.size > 1) {
                append("\n\nCross-check: The points above were compared across ")
                    .append(relevant.size).append(" distinct source items. Differences in dates, definitions, or reported figures should be checked against the cited source.")
            }
            append("\n\nSources used:")
            relevant.forEachIndexed { index, source ->
                if (source.url.isNotBlank()) {
                    append("\n[W").append(index + 1).append("] ")
                        .append(source.title.ifBlank { "Public website" })
                        .append(": ").append(source.url)
                }
            }
            if (summaryOnlyCount > 0) {
                append("\n\nEvidence limitation: ").append(summaryOnlyCount)
                    .append(" source(s) are search-provider summaries; their full pages were not independently retrieved. Treat these points as preliminary and open the cited pages to verify details.")
            }
            append("\n\nNote: Only retrieved website content or clearly labelled search-provider summaries are used here. The app must show the actual full-page count and research warning rather than claim the target was met.")
        }.trim()
        }.trim()
        return localize(answer, responseLanguage)
    }

    private fun parseSource(raw: String): Source? {
        val lines = raw.trim().lines()
        val contentLines = lines.filterNot { it.trim().startsWith("Source:", true) }
        val sourceLine = lines.lastOrNull { it.trim().startsWith("Source:", true) }.orEmpty()
        val url = sourceLine.substringAfter(":", "").trim()
        val hasHeading = contentLines.size >= 2
        val title = if (hasHeading) contentLines.first().trim() else "Public web result"
        val text = contentLines.drop(if (hasHeading) 1 else 0).joinToString(" ").trim()
        if (text.isBlank()) return null
        return Source(title, text, url)
    }

    private fun isRelevant(query: String, source: Source): Boolean {
        val stop = setOf("what", "when", "where", "which", "who", "why", "how", "does", "mean", "means", "meaning", "meant", "about", "explain", "define", "please", "tell", "give", "with", "from", "into", "that", "this", "the", "and", "for", "kya", "kaise", "kahan", "kyun", "batao", "samjhao", "hai", "hain", "aur", "mein", "ka", "ki", "ke")
        val terms = Regex("[a-z0-9]{3,}").findAll(query.lowercase(Locale.ROOT))
            .map { it.value }.filterNot { it in stop }.toSet()
        if (terms.isEmpty()) return true
        val haystack = (source.title + " " + source.text.take(1600)).lowercase(Locale.ROOT)
        val matched = terms.count { haystack.contains(it) }
        val required = if (terms.size <= 2) 1 else (terms.size + 1) / 2
        return matched >= required
    }

    private fun offlineKnowledgeFallback(question: String, language: String): String? {
        val answer = MathQuestionSolver.solve(question, language)
            ?: GeneralKnowledgeEngine.answer(question, language)
            ?: return null
        val note = if (language.equals("English", true)) {
            "Live website sources were unavailable or did not match this short prompt. This answer comes from Shahzad premium's built-in knowledge and has not been live-verified."
        } else {
            "Live website source available nahi hua ya is mukhtasar prompt se match nahi hua. Yeh jawab Shahzad premium ki built-in knowledge se hai; iski live web verification nahi hui."
        }
        return "$answer\n\n$note"
    }

    private fun privacyBlocked(language: String): String =
        if (language.equals("English", true)) {
            "For privacy, public website research was not attempted because the message may contain sensitive information. Remove passwords, API keys, and personal identifiers, then try again."
        } else {
            "Privacy ki wajah se public website research nahi ki gayi kyun ke message mein sensitive maloomat ho sakti hai. Passwords, API keys aur personal identifiers hata kar dobara try karein."
        }

    private fun offlineOrUnavailable(question: String, language: String): String =
        if (language.equals("English", true)) {
            "I could not retrieve a relevant live website source. I will not use offline knowledge as a substitute or invent facts. Please retry when public websites are reachable."
        } else {
            "Live website se relevant maloomat retrieve nahi hui. Main offline knowledge ko website ka badal bana kar jawab nahi dunga. Public websites available hon to dobara try karein."
        }

    private fun unavailable(language: String) =
        if (language.equals("English", true)) "Please enter a complete question so I can identify its topic."
        else "Meherbani karke mukammal sawal likhein taa-ke uska topic samajh sakoon."

    private fun localize(text: String, language: String): String {
        if (language.isBlank() || language.equals("English", true)) return text
        return runCatching { LanguageToolEngine.verifyAndRewrite(text, language) }.getOrDefault(text)
    }
}
