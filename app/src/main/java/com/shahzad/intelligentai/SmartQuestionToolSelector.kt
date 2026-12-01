package com.shahzad.intelligentai

/** Question-first router: puzzles are classified before catalogue/search intent. */
object SmartQuestionToolSelector {
    fun select(message: String): ToolRoute? {
        DeepAccuracyPipeline.directQuestionRoute(message)?.let { return it }
        val q = QuestionText.extract(message).lowercase()
        val number = when {
            Regex("(?i)(three|3)\\s*(switch|switches).*(three|3)\\s*(bulb|bulbs|light)|switches.*bulbs|bulbs.*switches").containsMatchIn(q) -> 94
            listOf("truth teller", "liar", "knight and knave", "always lies", "always tells the truth").any(q::contains) -> 95
            listOf("sequence", "next number", "number pattern", "missing number", "what comes next").any(q::contains) -> 96
            listOf("seating arrangement", "arrangement puzzle", "who sits", "schedule puzzle", "matching puzzle").any(q::contains) -> 97
            listOf("probability", "conditional probability", "monty hall", "coin toss", "dice puzzle").any(q::contains) -> 98
            listOf("riddle", "lateral thinking", "trick question", "brain teaser").any(q::contains) -> 99
            listOf("logic puzzle", "puzzle", "deduction puzzle", "solve this riddle").any(q::contains) -> 93
            listOf("exam notes", "quick revision", "study sheet", "exam summary", "prepare for exam", "chapter summary").any(q::contains) -> 91
            listOf("follow-up", "next step", "what should i do next", "continue this task").any(q::contains) -> 92
            listOf("thread context", "context memory", "thread memory", "carry forward context", "remember these decisions").any(q::contains) -> 90
            listOf("break this task", "decompose task", "split into steps", "multi-step plan").any(q::contains) -> 100
            listOf("check this answer", "contradictions", "quality check", "audit this response").any(q::contains) -> 101
            listOf("short answer", "make it concise", "compress explanation", "quick explanation").any(q::contains) -> 102
            listOf("compare options", "decision matrix", "which is better", "compare these choices").any(q::contains) -> 103
            listOf("edge cases", "hidden assumptions", "assumption audit", "failure cases").any(q::contains) -> 104
            else -> null
        } ?: return null
        val tool = ToolRegistry.allTools.firstOrNull { it.number == number } ?: return null
        return ToolRoute(tool, 95, "Question intent classified as " + tool.name + ".")
    }
}