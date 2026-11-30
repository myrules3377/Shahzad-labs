package com.shahzad.intelligentai

data class ToolRoute(val tool: ToolDefinition, val confidence: Int, val reason: String)

/** Keyword/intent router; no network calls and no hidden execution. */
object SmartToolRouter {
    private val signals = mapOf(
        1 to listOf("essay", "composition", "write an essay"), 2 to listOf("explain", "what is", "how does", "teach me", "concept"),
        3 to listOf("summarize", "summary", "khulasa"), 4 to listOf("study notes", "short notes", "revision notes", "notes banao"), 5 to listOf("question", "answer", "solve", "jawab"),
        6 to listOf("grammar", "proofread", "polish", "clarity"), 7 to listOf("translate", "translation", "roman urdu", "urdu mein"), 8 to listOf("outline", "document outline"),
        9 to listOf("vocabulary", "meaning of word"), 10 to listOf("revision checklist", "study checklist", "exam revision"),
        11 to listOf("read code", "explain this code", "explain code", "codebase", "architecture"), 12 to listOf("code error", "fix error in code", "code bug", "bug", "error", "exception", "crash", "debug"),
        13 to listOf("edit code", "change this file", "code change", "patch"), 14 to listOf("add feature", "implement feature", "feature request"),
        15 to listOf("removed code", "cancelled code", "archive removed"), 16 to listOf("change log", "added changes", "log new code"), 17 to listOf("diff", "git diff", "compare changes"),
        18 to listOf("rollback", "revert", "restore snapshot"), 19 to listOf("build log", "build failed", "gradle error", "apk build"), 20 to listOf("release notes", "changelog"),
        21 to listOf("video url", "video link", "analyze video source"), 22 to listOf("extract audio", "audio extraction", "video se audio"),
        23 to listOf("transcribe", "speech to text", "audio transcription"), 24 to listOf("srt", "subtitles", "subtitle file"),
        25 to listOf("video translate", "translate captions", "translate subtitles"), 26 to listOf("voiceover", "dubbing", "dub script"),
        27 to listOf("audio bitrate", "audio format", "mp3 bitrate"), 28 to listOf("extract thumbnail", "video frame", "thumbnail from video"),
        29 to listOf("media metadata", "video duration", "video resolution"), 30 to listOf("align captions", "bilingual captions", "caption alignment"),
        31 to listOf("image prompt", "generate image prompt", "picture prompt"), 32 to listOf("image composition", "lighting plan", "image style"),
        33 to listOf("image alt text", "image caption", "describe image"), 34 to listOf("wireframe", "ui layout", "screen layout", "screen design"),
        35 to listOf("color palette", "theme tokens", "dark theme colors"), 36 to listOf("icon concept", "badge design", "status badge"),
        37 to listOf("flowchart", "mermaid", "process diagram", "diagram"), 38 to listOf("poster", "thumbnail text", "poster headline"),
        39 to listOf("visual assets", "asset checklist", "design assets"), 40 to listOf("review prompt", "visual quality", "review design prompt"),
        41 to listOf("workflow", "route my task", "which tool", "tool sequence"), 42 to listOf("multi step", "break down task", "task plan", "step by step plan"),
        43 to listOf("summarize this chat", "summarize conversation", "long chat summary", "context summary", "summarize notes"), 44 to listOf("pros and cons", "compare options", "decision analysis", "which option"),
        45 to listOf("action items", "to do checklist", "checklist for task"), 46 to listOf("quality review", "review output", "check this draft", "find mistakes"),
        47 to listOf("format this", "convert to table", "structure this text", "make a list"), 48 to listOf("clarify", "follow up questions", "incomplete request", "what details needed"),
        49 to listOf("session recap", "handoff notes", "continue later", "recap this session"), 50 to listOf("vault status", "api key status", "readiness diagnostic", "check api vault")
    )

    fun select(message: String): ToolRoute? {
        val text = message.lowercase().trim()
        if (text.isBlank()) return null
        val genericTerms = setOf("explain", "question", "answer", "help", "summarize", "translate", "review", "what is", "how does", "teach me", "concept")
        val ranked = mutableListOf<Pair<ToolDefinition, Int>>()
        for ((number, phrases) in signals) {
            var score = 0
            for (phrase in phrases) {
                score += when {
                    text.contains(phrase) -> if (phrase in genericTerms) 1 else phrase.split(" ").size * 3 + 3
                    phrase.split(" ").size == 1 && text.split(Regex("[^a-z0-9]+")).contains(phrase) -> if (phrase in genericTerms) 1 else 2
                    else -> 0
                }
            }
            if (score > 0) {
                val definition = ToolRegistry.allTools.firstOrNull { it.number == number }
                if (definition != null) ranked.add(definition to score)
            }
        }
        val sorted = ranked.sortedByDescending { it.second }
        val best = sorted.firstOrNull() ?: return ToolRoute(ToolRegistry.allTools.first { it.number == 5 }, 1, "General question fallback; using the Q&A flow.")
        val runnerUp = sorted.getOrNull(1)
        if (best.second < 2 || (runnerUp != null && runnerUp.second == best.second)) return ToolRoute(ToolRegistry.allTools.first { it.number == 5 }, 1, "General question fallback; using the Q&A flow.")
        return ToolRoute(best.first, best.second, "Prompt intent matched ${best.first.name}.")
    }
}