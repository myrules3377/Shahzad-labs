package com.shahzad.intelligentai

/** Extracts the actual user message from the app's prompt envelope. */
object QuestionText {
    fun extract(raw: String): String {
        val markers = listOf("USER QUESTION:", "User input:", "USER QUESTION")
        var value = raw
        markers.forEach { marker ->
            val index = value.lastIndexOf(marker, ignoreCase = true)
            if (index >= 0) value = value.substring(index + marker.length)
        }
        return value.substringBefore("SPECIALIST TOOL INSTRUCTIONS:")
            .substringBefore("PRIVATE ARCHIVE CONTEXT:")
            .trim()
    }
}

/** Deterministic first stage: identity, greetings and equations must bypass catalogue tools. */
object DeepAccuracyPipeline {
    fun directQuestionRoute(message: String): ToolRoute? {
        val q = QuestionText.extract(message).lowercase().trim()
        if (q.isBlank()) return null
        val identity = Regex("(?i).*(who are you|what are you|your name|who is your owner|who is your ower|who is your creator|who owns you|who made you|who created you|tum kaun ho|aap kaun hain|tumhara owner|tumhara creator|owner kaun hai|creator kaun hai).*")
        val greeting = q in setOf("hi", "hello", "hey", "salam", "assalamualaikum", "good morning", "good afternoon", "good evening")
        val equation = q.contains("x") && q.contains("=") && Regex("(?i)x\\s*(?:\\^\\s*2|²)").containsMatchIn(q)
        if (identity.matches(q) || greeting || equation) {
            val qa = ToolRegistry.allTools.firstOrNull { it.number == 5 } ?: return null
            return ToolRoute(qa, 100, "Direct deterministic question route.")
        }
        return null
    }

    fun isExplicitResearchRequest(message: String): Boolean {
        val q = QuestionText.extract(message)
        return Regex("(?i)\\b(search the web|web search|public web research|research online|look up online|latest news|current news|find sources|give me sources)\\b")
            .containsMatchIn(q)
    }
}
