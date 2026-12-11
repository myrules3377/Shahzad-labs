package com.shahzad.intelligentai

import java.util.Locale

/** Bounded query planning for multi-angle public research. */
internal data class ResearchQueryPlan(
    val originalQuestion: String,
    val intent: String,
    val queries: List<String>
)

internal object ResearchQueryPlanner {
    private const val DEFAULT_MAX_QUERIES = 4
    private const val MAX_QUERY_LENGTH = 200

    fun plan(rawQuestion: String, maxQueries: Int = DEFAULT_MAX_QUERIES): ResearchQueryPlan {
        val question = rawQuestion.replace(Regex("\\s+"), " ").trim()
            .trimEnd('.', '?', '!', ';', ':')
            .take(MAX_QUERY_LENGTH)
        if (question.isBlank()) return ResearchQueryPlan("", "empty", emptyList())

        val lower = question.lowercase(Locale.ROOT)
        val intent = when {
            hasAny(lower, "compare", "comparison", "difference between", "versus", " vs ", "muqabla", "farq") -> "comparison"
            hasAny(lower, "cause", "causes", "why", "effect", "effects", "impact", "kyun", "asraat", "wajuhat", "asar") -> "causes_effects"
            hasAny(lower, "history", "timeline", "origin", "origins", "when did", "tareekh", "ibtida", "kab shuru") -> "historical"
            hasAny(lower, "latest", "current", "today", "recent", "updated", "this year") -> "current"
            hasAny(lower, "define", "definition", "meaning", "what is", "what are", "kya hai", "matlab") -> "definition"
            else -> "general"
        }

        val angles = when (intent) {
            "comparison" -> listOf("key differences and similarities", "advantages limitations and use cases")
            "causes_effects" -> listOf("main causes and contributing factors", "effects evidence and long-term impact")
            "historical" -> listOf("historical background and key events", "timeline and primary historical sources")
            "current" -> listOf("latest official updates and publication dates", "recent evidence and authoritative sources")
            "definition" -> listOf("definition key concepts and examples", "authoritative explanations and references")
            else -> listOf("overview key facts and important context", "reliable sources evidence and recent developments")
        }

        val limit = maxQueries.coerceIn(1, 4)
        val planned = buildList {
            add(question)
            angles.forEach { angle -> add("$question $angle") }
        }.map { it.take(MAX_QUERY_LENGTH).trim() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(limit)

        return ResearchQueryPlan(question, intent, planned)
    }

    private fun hasAny(value: String, vararg terms: String): Boolean =
        terms.any { value.contains(it) }
}
