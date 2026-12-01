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
        21 to listOf("video url", "video link", "analyze video source", "generate video", "create video", "make a video"), 22 to listOf("extract audio", "audio extraction", "video se audio"),
        23 to listOf("transcribe", "speech to text", "audio transcription"), 24 to listOf("srt", "subtitles", "subtitle file"),
        25 to listOf("video translate", "translate captions", "translate subtitles"), 26 to listOf("voiceover", "dubbing", "dub script"),
        27 to listOf("audio bitrate", "audio format", "mp3 bitrate"), 28 to listOf("extract thumbnail", "video frame", "thumbnail from video"),
        29 to listOf("media metadata", "video duration", "video resolution"), 30 to listOf("align captions", "bilingual captions", "caption alignment"),
        31 to listOf("image prompt", "generate image prompt", "picture prompt", "generate image", "create image", "make a picture", "draw a picture"), 32 to listOf("image composition", "lighting plan", "image style"),
        33 to listOf("image alt text", "image caption", "describe image"), 34 to listOf("wireframe", "ui layout", "screen layout", "screen design"),
        35 to listOf("color palette", "theme tokens", "dark theme colors"), 36 to listOf("icon concept", "badge design", "status badge"),
        37 to listOf("flowchart", "mermaid", "process diagram", "diagram"), 38 to listOf("poster", "thumbnail text", "poster headline"),
        39 to listOf("visual assets", "asset checklist", "design assets"), 40 to listOf("review prompt", "visual quality", "review design prompt"),
        41 to listOf("workflow", "route my task", "which tool", "tool sequence"), 42 to listOf("multi step", "break down task", "task plan", "step by step plan"),
        43 to listOf("summarize this chat", "summarize conversation", "long chat summary", "context summary", "summarize notes"), 44 to listOf("pros and cons", "compare options", "decision analysis", "which option"),
        45 to listOf("action items", "to do checklist", "checklist for task"), 46 to listOf("quality review", "review output", "check this draft", "find mistakes"),
        47 to listOf("format this", "convert to table", "structure this text", "make a list", "generate pdf", "create pdf", "export as pdf", "make a pdf"), 48 to listOf("clarify", "follow up questions", "incomplete request", "what details needed"),
        49 to listOf("session recap", "handoff notes", "continue later", "recap this session"), 50 to listOf("vault status", "api key status", "readiness diagnostic", "check api vault"),
        51 to listOf("search my saved files", "search saved study files"),
        52 to listOf("search saved pdf", "saved book index"),
        53 to listOf("saved document details"),
        54 to listOf("search saved authors in my notes"),
        55 to listOf("search my subject notes"),
        56 to listOf("find my local study resources"),
        57 to listOf("preview saved document text"),
        58 to listOf("draft a study reference from my details"),
        59 to listOf("reading plan", "book reading schedule", "reading roadmap"),
        60 to listOf("inspect saved document metadata"),
        61 to listOf("deep concept analysis", "analyze concept deeply", "concept breakdown"),
        62 to listOf("critical thinking", "evaluate argument", "counterargument analysis"),
        63 to listOf("synthesize sources", "compare sources", "source synthesis"),
        64 to listOf("evidence checker", "claim evidence", "verify these claims"),
        65 to listOf("root cause analysis", "find root cause", "cause investigation"),
        66 to listOf("scenario analysis", "assumption analysis", "what if analysis"),
        67 to listOf("structured problem solving", "solve complex problem", "problem solver"),
        68 to listOf("knowledge gaps", "missing information", "research gaps"),
        69 to listOf("research hypothesis", "testable hypothesis", "research question hypothesis"),
        70 to listOf("concept map", "learning map", "map concepts"),
        71 to listOf("public web research plan", "research plan", "research strategy"),
        72 to listOf("source credibility", "evaluate source", "source reliability"),
        73 to listOf("research brief", "write research brief", "research summary brief"),
        74 to listOf("multilingual glossary", "topic glossary", "english urdu glossary"),
        75 to listOf("roman urdu style", "rewrite roman urdu", "roman urdu mein likho"),
        76 to listOf("language tone", "match my language", "reading level"),
        77 to listOf("refine research question", "narrow research topic", "focused research question"),
        78 to listOf("research workflow", "research agent workflow", "research checkpoints"),
        79 to listOf("synthesize research notes", "combine reading notes", "research notes summary"),
        80 to listOf("learning mentor", "guided learning path", "study roadmap"),
        81 to listOf("always reply in", "always talk in", "reply in", "answer in", "talk in", "respond in", "speak in", "switch language", "change language", "language command", "roman urdu mein baat"),
        82 to listOf("active language", "current reply language", "show chat language"),
        83 to listOf("translate this", "translate into my language", "language translator"),
        84 to listOf("verify output language", "rewrite in my language", "check reply language"),
        85 to listOf("polish language", "make wording clear", "improve clarity and tone"),
        86 to listOf("turn question into logical questions", "make this question analytical", "question converter", "logical question"),
        87 to listOf("what why how", "structure this information", "organize information", "information structurer"),
        88 to listOf("psychology biases", "human psychology", "dark psychology awareness", "cognitive bias", "persuasion awareness"),
        89 to listOf("map this argument", "premise evidence conclusion", "logic argument map", "check logical argument"),
        90 to listOf("context memory", "thread memory", "weave context", "carry forward decisions"),
        91 to listOf("exam quick synth", "study exam synthesizer", "exam study sheet", "quick revision sheet"),
        92 to listOf("follow-up builder", "next step builder", "smart follow up"),
        93 to listOf("classic logic puzzle", "deduction puzzle", "solve this puzzle"),
        94 to listOf("three switches three bulbs", "3 switches 3 bulbs", "switches and bulbs riddle"),
        95 to listOf("truth teller liar", "knight and knave", "liar puzzle"),
        96 to listOf("number sequence puzzle", "pattern solver", "missing number sequence"),
        97 to listOf("constraint puzzle", "seating arrangement puzzle", "logic grid puzzle"),
        98 to listOf("probability puzzle", "conditional probability puzzle", "monty hall"),
        99 to listOf("lateral thinking puzzle", "brain teaser", "riddle solver"),
        100 to listOf("multi step task decomposer", "decompose this task", "split task into steps"),
        101 to listOf("answer quality checker", "contradiction checker", "audit this answer"),
        102 to listOf("fast explanation", "compress this explanation", "shorten answer"),
        103 to listOf("decision matrix", "compare options matrix", "compare and decide"),
        104 to listOf("edge case auditor", "assumption auditor", "find edge cases")
    )

    /** Numbers explicitly covered by the agent's intent-signal catalogue. */
    fun boundToolNumbers(): Set<Int> = signals.keys

    fun select(message: String): ToolRoute? {
        SmartQuestionToolSelector.select(message)?.let { return it }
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