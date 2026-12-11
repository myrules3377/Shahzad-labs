package com.shahzad.intelligentai

/** Live unique-website retrieval targets pursued until reached or the bounded retry window ends. */
internal object AdvancedResearchPolicy {
    const val NORMAL_MAX_SOURCES = 12
    const val ADVANCED_MAX_SOURCES = 24
    const val PRO_MAX_SOURCES = 50
    const val ADVANCED_PRO_MAX_SOURCES = 100
    const val CUSTOM_MAX_SOURCES = 200
    const val MAX_TOTAL_RESEARCH_SECONDS = 22L

    val modes = listOf("Normal", "Advanced", "Pro", "Advanced Pro", "Custom")

    fun shouldRunResearch(userExplicitlySelected: Boolean, prompt: String): Boolean {
        if (!userExplicitlySelected) return false
        val normalized = prompt.trim().lowercase().trimEnd('.', '?', '!', ' ')
        if (normalized.isBlank()) return false
        val socialOnly = setOf(
            "hi", "hello", "hey", "good morning", "good afternoon", "good evening",
            "how are you", "thanks", "thank you", "ok", "okay", "bye", "goodbye",
            "who are you", "what is your name"
        )
        if (normalized in socialOnly) return false
        // Short subject prompts such as "Pakistan", "Science", or "police"
        // are valid research requests when Internet mode is enabled.
        val shortSubject = normalized.length <= 100 && normalized.split(Regex("\\s+")).size <= 3
        return shortSubject || PublicResearchIntent.shouldSearchPublicly(prompt)
    }

    /** Preserve the user's selected tier even for short or simple questions. */
    fun effectiveMode(requestedMode: String, @Suppress("UNUSED_PARAMETER") prompt: String): String =
        requestedMode.takeIf { it in modes } ?: "Normal"

    fun requiresCompleteTarget(explicitResearchModeSelected: Boolean, @Suppress("UNUSED_PARAMETER") mode: String): Boolean =
        explicitResearchModeSelected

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
