package com.shahzad.intelligentai

import java.util.Locale
import kotlin.math.ceil

/**
 * Conservative lexical corroboration across independently retrieved source hosts.
 * This is a text-overlap signal, not a claim that matching statements are true.
 */
internal object ResearchEvidenceVerifier {
    private val stopWords = setOf(
        "about", "after", "again", "also", "among", "because", "been", "being",
        "could", "does", "from", "have", "into", "more", "most", "other", "over",
        "same", "some", "such", "than", "that", "their", "them", "then", "there",
        "these", "they", "this", "those", "through", "under", "very", "what",
        "when", "where", "which", "while", "with", "would", "your", "into",
        "kya", "kaise", "kahan", "kyun", "batao", "samjhao", "hai", "hain",
        "aur", "mein", "ka", "ki", "ke"
    )

    fun corroboratingSourceCount(
        sentence: String,
        primarySourceIndex: Int,
        sourceTexts: List<String>
    ): Int {
        val targetTokens = tokens(sentence)
        if (targetTokens.size < 3) return 0
        return sourceTexts.indices.count { sourceIndex ->
            if (sourceIndex == primarySourceIndex) return@count false
            sourceTexts[sourceIndex]
                .split(Regex("(?<=[.!?])\\s+|\\n+"))
                .any { candidate ->
                    val candidateTokens = tokens(candidate)
                    if (candidateTokens.size < 3) return@any false
                    val overlap = targetTokens.intersect(candidateTokens).size
                    val threshold = maxOf(3, ceil(minOf(targetTokens.size, candidateTokens.size) * 0.35).toInt())
                    overlap >= threshold
                }
        }
    }

    private fun tokens(value: String): Set<String> =
        Regex("[\\p{L}\\p{N}]{4,}").findAll(value.lowercase(Locale.ROOT))
            .map { it.value }
            .filterNot { it in stopWords }
            .toSet()
}
