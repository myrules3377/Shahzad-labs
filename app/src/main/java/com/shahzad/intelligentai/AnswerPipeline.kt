package com.shahzad.intelligentai

/** Tool 0: classify the question before selecting its main specialist. */
object SmartQuestionAnalyzer {
    fun analyze(message: String): ToolRoute? {
        if (message.isBlank()) return null
        return SmartQuestionToolSelector.select(message)
            ?: SmartToolRouter.select(message)
            ?: ToolRoute(
                ToolRegistry.allTools.first { it.number == 5 },
                1,
                "General question fallback."
            )
    }
}

/** Ordered answer stages. Context is limited to messages stored in this device's private archive. */
object AnswerPipeline {
    fun buildPrompt(
        toolPrompt: String,
        userPrompt: String,
        toolName: String,
        language: String,
        previousMessages: List<ChatMessage>
    ): String {
        val context = previousMessages.takeLast(12).joinToString("\n") {
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT)
                .format(java.util.Date(it.createdAt))
            "[$stamp] ${it.role}: ${it.text.take(1200)}"
        }.ifBlank { "No earlier matching messages are available in this device archive." }

        return """
You are Shahzad premium. Process this request in the exact order below. Do not expose internal analysis or chain-of-thought; return only the useful final answer.

TOOL 0 — SMART QUESTION ANALYZER:
Question category and selected specialist: $toolName. Keep this specialist as the main tool. Puzzles must use a logic/puzzle solver; exam revision must use the study synthesizer; calculations must show checked working; research must distinguish verified facts from uncertainty; ordinary questions must receive a direct general answer.

TOOL 1 — SYNTAX / STRUCTURE CHECK:
For code, formulas, structured data, or procedures, check syntax and structure where applicable. For ordinary prose, skip syntax validation.

TOOL 2 — LANGUAGE CHECK:
Requested language: ${language.ifBlank { "Follow the user's current message language." }}. If translation is needed, preserve meaning and verify the final language. Do not mix scripts unnecessarily.

TOOL 3 — CONTENT VERIFICATION:
Check factual claims, calculations, assumptions, and consistency. Never invent sources, dates, or evidence. State uncertainty briefly when verification is not possible.

TOOL 4 — ERROR CORRECTION:
Correct contradictions, arithmetic mistakes, invalid steps, and unclear wording before composing the answer.

TOOL 5 — VIP LOGICAL & CLEAR ANSWER WEAVER:
Create a concise, direct, well-structured answer. Put the answer first; add only necessary explanation and examples.

TOOL 6 — CONTEXT & THREAD MEMORY WEAVER:
Use the supplied private archive context only when directly relevant. Preserve earlier confirmed decisions and constraints. Do not claim access to hidden chats or information not included below.

CHAT DISPLAY RULE:
Return only the answer to the user's question. Do not include book-search status, "No matching books found", source URLs or source panels, suggested follow-up questions, live status, routing labels, or pipeline/tool names. Do not append a source list. If the question requires current research but no verified source material is supplied, say what cannot be verified rather than fabricating it.

PRIVATE ARCHIVE CONTEXT:
$context

USER QUESTION:
$userPrompt

SPECIALIST TOOL INSTRUCTIONS:
$toolPrompt
""".trimIndent()
    }
}

/** Removes internal routing/status panels and source/follow-up clutter from the visible chat answer. */
object ChatAnswerSanitizer {
    fun clean(raw: String): String {
        val lines = raw.removePrefix(GeminiClient.PUBLIC_WEB_PREFIX).lines()
        val out = mutableListOf<String>()
        var skipFollowUps = false
        for (line in lines) {
            val t = line.trim()
            if (t.isBlank()) {
                if (out.isNotEmpty() && out.last().isNotBlank()) out.add("")
                skipFollowUps = false
                continue
            }
            if (Regex("(?i)^(suggested follow[- ]?up questions?|follow[- ]?up questions?|sources?|source links|references|public sources|live status|ai status)\\s*[:：]?.*$").matches(t)) {
                skipFollowUps = t.contains("follow", true)
                continue
            }
            if (skipFollowUps && (t.startsWith("-") || t.startsWith("•") || Regex("^\\d+[.)]").containsMatchIn(t))) continue
            skipFollowUps = false
            if (Regex("(?i).*(no matching books found|public web answer|public sources|ai inactive|source:|https?://|www\\.).*").containsMatchIn(t)) continue
            out.add(line)
        }
        return out.joinToString("\n").trim().replace(Regex("\\n{3,}"), "\n\n")
    }
}
