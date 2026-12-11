package com.shahzad.intelligentai

/** Live unique-website retrieval targets pursued until reached or the bounded retry window ends. */
internal object AdvancedResearchPolicy {
    const val NORMAL_MAX_SOURCES = 12
    const val ADVANCED_MAX_SOURCES = 24
    const val PRO_MAX_SOURCES = 50
    const val ADVANCED_PRO_MAX_SOURCES = 100
    const val CUSTOM_MAX_SOURCES = 200
    const val MAX_TOTAL_RESEARCH_SECONDS = 1800L

    val modes = listOf("Normal", "Advanced", "Pro", "Advanced Pro", "Custom")

    fun shouldRunResearch(userExplicitlySelected: Boolean, prompt: String): Boolean =
        userExplicitlySelected && PublicResearchIntent.shouldSearchPublicly(prompt)

    /**
     * Short questions and recognizable subject fragments use the Normal tier even
     * if an Advanced/Custom tier was last selected. Deep requests keep their tier.
     */
    fun effectiveMode(requestedMode: String, prompt: String): String {
        val normalized = prompt.lowercase().trim().trimEnd('?', '.', '!', ' ')
        val depthSignals = listOf(
            "deep research", "comprehensive", "in detail", "history", "historical",
            "impact", "causes", "effects", "compare", "comparison", "analysis",
            "literature review", "sources", "websites", "research report"
        )
        val simplePrompt = normalized.length in 1..120 &&
            depthSignals.none(normalized::contains)
        return if (simplePrompt) "Normal" else requestedMode
    }

    fun requiresCompleteTarget(explicitResearchModeSelected: Boolean, mode: String): Boolean =
        explicitResearchModeSelected && mode != "Normal"

    fun maxSources(mode: String, @Suppress("UNUSED_PARAMETER") custom: Int = CUSTOM_MAX_SOURCES): Int = when (mode) {
        "Advanced" -> ADVANCED_MAX_SOURCES
        "Pro" -> PRO_MAX_SOURCES
        "Advanced Pro" -> ADVANCED_PRO_MAX_SOURCES
        "Custom" -> CUSTOM_MAX_SOURCES
        else -> NORMAL_MAX_SOURCES
    }

    @Deprecated("Use an explicit research mode")
    fun maxSources(advancedEnabled: Boolean): Int =
        if (advancedEnabled) ADVANCED_MAX_SOURCES else NORMAL_MAX_SOURCES
}
