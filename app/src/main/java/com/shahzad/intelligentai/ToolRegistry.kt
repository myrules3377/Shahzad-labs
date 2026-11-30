package com.shahzad.intelligentai

data class ToolParameter(val name: String, val description: String)

data class ToolSection(val id: String, val title: String, val description: String)

data class ToolDefinition(
    val id: String,
    val number: Int,
    val sectionId: String,
    val name: String,
    val description: String,
    val parameters: List<ToolParameter>,
    val studyInstruction: String? = null,
    val requiredVaultKey: String? = null,
    val localOnly: Boolean = false
) {
    fun statusLabel(vault: SecureVault): String {
        if (sectionId == "study" || sectionId == "code") {
            if (!vault.has("agent_key")) return "Not Set"
            return if (sectionId == "code") "Active • Gemini analysis/proposals" else "Active • Gemini key saved"
        }
        if (sectionId == "media") {
            if (number in setOf(22, 23, 28, 29)) return "Not Set • media adapter pending"
            if (localOnly) return "Active • on-device utility"
            if (requiredVaultKey != null && vault.has(requiredVaultKey)) return "Active • key saved; Gemini text request"
            return "Not Set"
        }
        return "Not Set • integration pending"
    }

    fun buildPrompt(userInput: String): String {
        val instruction = studyInstruction ?: "Help with the user's request."
        return """You are Shahzad premium's AI assistant.
Task: $instruction
Requirements: Be accurate, clear, age-appropriate, and distinguish facts from uncertainty.
User input:
$userInput"""
    }
}

object ToolRegistry {
    val sections = listOf(
        ToolSection("study", "Study & Writing", "Learning, writing and language tools."),
        ToolSection("code", "VIP Code & Change History", "Code review, safe change proposals, audit records, diff and build-log analysis."),
        ToolSection("media", "Media", "Image, audio, video and translation tool slots."),
        ToolSection("productivity", "Productivity", "Planning, notes and personal workflow tool slots."),
        ToolSection("developer", "Developer", "Research, integrations and advanced developer tool slots.")
    )

    private fun tool(
        number: Int, section: String, name: String, description: String,
        parameters: List<ToolParameter> = listOf(ToolParameter("input", "Text or context")),
        instruction: String? = null,
        requiredVaultKey: String? = null,
        localOnly: Boolean = false
    ) = ToolDefinition("tool_$number", number, section, name, description, parameters, instruction, requiredVaultKey, localOnly)

    private val topic = ToolParameter("topic", "Subject, question or source text")
    private val style = ToolParameter("style", "Optional tone, length or output format")
    private val context = ToolParameter("context", "Relevant code, repository path or change details")

    val allTools = listOf(
        tool(1, "study", "Essay writer", "Draft a structured essay from a topic.", listOf(topic, style), "Write a well-structured essay with an introduction, coherent body and conclusion."),
        tool(2, "study", "Topic explainer", "Explain a topic in clear, stepwise language.", listOf(topic, style), "Explain the topic step by step with a simple everyday example."),
        tool(3, "study", "Summary maker", "Summarize supplied text without inventing facts.", listOf(topic, style), "Summarize the supplied material, preserving its key facts."),
        tool(4, "study", "Short notes builder", "Turn supplied material into concise revision notes.", listOf(topic, style), "Create concise, organized study notes."),
        tool(5, "study", "Q&A helper", "Answer a question and explain the reasoning.", listOf(topic), "Answer the question and explain the reasoning clearly."),
        tool(6, "study", "Grammar & clarity polisher", "Improve grammar and clarity while preserving meaning.", listOf(topic, style), "Correct grammar and improve clarity without changing the intended meaning."),
        tool(7, "study", "Roman Urdu / English / Urdu converter", "Convert text between Roman Urdu, English and Urdu.", listOf(topic, ToolParameter("target_language", "Roman Urdu, English or Urdu")), "Translate the supplied text into the requested target language. Preserve meaning."),
        tool(8, "study", "Outline maker", "Create a logical outline for a topic or document.", listOf(topic, style), "Create a logical hierarchical outline."),
        tool(9, "study", "Vocabulary builder", "Explain useful vocabulary with examples.", listOf(topic, style), "Build a vocabulary list with simple definitions and example sentences."),
        tool(10, "study", "Revision checklist", "Create a practical checklist from a topic or notes.", listOf(topic), "Create a revision checklist with clear, actionable items."),

        tool(11, "code", "Codebase reader", "Review code text supplied by the user.", listOf(context, ToolParameter("file_path", "Repository-relative file path")), "Review only the code text supplied in this prompt. Explain architecture, important files, dependencies and limitations. Do not claim repository access unless file contents are supplied."),
        tool(12, "code", "Bug explainer", "Explain a supplied error and likely causes.", listOf(context, ToolParameter("error", "Exact error text")), "Diagnose the supplied error. Separate confirmed facts from likely causes, then give safe, ordered troubleshooting steps."),
        tool(13, "code", "Targeted code editor", "Prepare a narrowly scoped code change proposal.", listOf(context, ToolParameter("file_path", "Target file"), ToolParameter("change", "Requested edit")), "Propose the smallest targeted code edit. Return file path, rationale, and a unified diff or clearly marked replacement snippet. Never claim the file was changed; require human review before applying."),
        tool(14, "code", "Feature adder", "Plan and specify a feature implementation.", listOf(context, ToolParameter("feature", "Feature requirements")), "Design an implementation plan for the requested feature. Identify affected files, interfaces, tests and risks. Provide code proposals only; do not claim implementation or commit."),
        tool(15, "code", "Cancelled / removed code archive", "Prepare an audit entry for removed or cancelled code.", listOf(context, ToolParameter("reason", "Why code was removed or cancelled")), "Create a structured audit-record draft with timestamp placeholder, file/path, removed or cancelled change summary, reason, related commit placeholder and reviewer. Do not claim this record is persisted."),
        tool(16, "code", "Added changes log", "Prepare a change-log entry for newly added code.", listOf(context, ToolParameter("commit", "Commit or change reference")), "Create a structured added-change log draft with file/path, summary, motivation, tests, related commit placeholder and reviewer. Do not claim this record is persisted."),
        tool(17, "code", "Diff summary", "Summarize a supplied Git diff.", listOf(context, ToolParameter("diff", "Unified diff text")), "Summarize the supplied diff by file, behavior change, additions, removals, compatibility risks and recommended tests. Do not infer changes absent from the diff."),
        tool(18, "code", "Rollback snapshot", "Prepare a rollback review plan for a supplied snapshot.", listOf(context, ToolParameter("snapshot", "Snapshot or commit identifier")), "Assess the supplied snapshot or commit reference and prepare a rollback checklist, affected-scope summary and verification plan. This is planning only; never claim to create or restore a snapshot."),
        tool(19, "code", "Build checker", "Inspect supplied build output and report errors.", listOf(context, ToolParameter("build_log", "Build output or log")), "Inspect the supplied build log. Identify the first actionable failure, likely cause, exact evidence and a minimal safe fix. Do not claim to run a build."),
        tool(20, "code", "Release notes", "Draft release notes from supplied changes.", listOf(context, ToolParameter("changes", "Change list or commit summaries")), "Draft concise release notes using only supplied changes. Separate features, fixes, known limitations and upgrade notes; do not invent shipped work."),

        tool(21, "media", "Video link/source analyzer", "Check URL format, source type and likely playback compatibility.", listOf(ToolParameter("source_url", "HTTP/HTTPS media or stream URL")), "Analyze a user-supplied video URL. Explain direct-file versus playlist versus webpage behavior and compatibility limitations.", localOnly = true),
        tool(22, "media", "Audio/speech extractor", "Prepare a safe local-media audio extraction workflow.", listOf(ToolParameter("media_uri_or_source", "Local video URI or accessible media source"), ToolParameter("output_format", "M4A/AAC/WAV")), requiredVaultKey = "audio_key"),
        tool(23, "media", "Speech-to-text transcriber", "Transcribe selected speech/audio using a compatible speech provider.", listOf(ToolParameter("audio_source", "Selected audio file or supported source"), ToolParameter("language", "Auto or spoken language")), requiredVaultKey = "audio_key"),
        tool(24, "media", "Subtitle/SRT generator", "Convert transcript lines into timestamped SRT subtitles.", listOf(ToolParameter("transcript", "One subtitle line per line"), ToolParameter("seconds_per_line", "Approximate duration per line")), "Format the supplied transcript as numbered SRT cues. If precise timings are not supplied, label generated timings as estimates.", localOnly = true),
        tool(25, "media", "Video translator", "Translate captions or scripts between Roman Urdu, Urdu and English.", listOf(ToolParameter("captions_or_script", "Original captions/script"), ToolParameter("target_language", "Roman Urdu, Urdu or English")), "Translate the supplied captions/script into the requested language. Preserve speaker labels, timestamps and meaning.", requiredVaultKey = "video_key"),
        tool(26, "media", "Voiceover/dubbing helper", "Prepare translated voiceover scripts and dubbing guidance.", listOf(ToolParameter("translated_script", "Approved translated script"), ToolParameter("voice_style", "Tone, pace and speaker notes")), "Prepare a voiceover-ready script with pronunciation notes, timing guidance and speaker labels. Do not claim audio was generated.", requiredVaultKey = "audio_key"),
        tool(27, "media", "Audio format/bitrate planner", "Suggest format and bitrate based on quality and file size.", listOf(ToolParameter("use_case", "Speech, music, small file or high quality")), "Recommend an audio format and bitrate based on the supplied use case and explain quality/file-size trade-offs.", localOnly = true),
        tool(28, "media", "Thumbnail/frame extractor", "Describe a local video frame/thumbnail extraction workflow.", listOf(ToolParameter("video_source", "Local video URI or supported direct URL"), ToolParameter("timestamp", "Optional frame timestamp")), requiredVaultKey = "image_key"),
        tool(29, "media", "Media metadata inspector", "Inspect media duration, dimensions, MIME type and source details.", listOf(ToolParameter("media_source", "Local media URI or direct media URL")), "Explain which metadata can be read from the provided media source and distinguish unknown values from measured values.", localOnly = true),
        tool(30, "media", "Bilingual script/caption aligner", "Align original and translated caption lines side by side.", listOf(ToolParameter("original_lines", "Original caption lines"), ToolParameter("translated_lines", "Translated caption lines")), "Align original and translated lines in a two-column table. Preserve order and flag unmatched or ambiguous lines.", requiredVaultKey = "video_key"),

        tool(31, "productivity", "Task list", "Organize supplied tasks."),
        tool(32, "productivity", "Daily planner", "Create a daily plan."),
        tool(33, "productivity", "Reminder draft", "Prepare reminder details."),
        tool(34, "productivity", "Checklist", "Create a task checklist."),
        tool(35, "productivity", "Calendar notes", "Structure calendar notes."),
        tool(36, "productivity", "Document helper", "Organize document content."),
        tool(37, "productivity", "Email draft", "Draft an email from supplied details."),
        tool(38, "productivity", "Meeting notes", "Structure meeting notes."),
        tool(39, "productivity", "Calculator helper", "Explain a calculation."),
        tool(40, "productivity", "File organizer", "Suggest a file organization plan."),

        tool(41, "developer", "GitHub repository overview", "Summarize supplied repository metadata."),
        tool(42, "developer", "GitHub file reader", "Review supplied repository file contents."),
        tool(43, "developer", "GitHub file creator", "Prepare a new file proposal."),
        tool(44, "developer", "GitHub file updater", "Prepare a targeted file update."),
        tool(45, "developer", "Git commit planner", "Prepare a safe commit summary."),
        tool(46, "developer", "Branch overview", "Explain supplied branch information."),
        tool(47, "developer", "Workflow status", "Interpret supplied Actions status."),
        tool(48, "developer", "APK build guide", "Explain Android APK build steps."),
        tool(49, "developer", "API configuration helper", "Review API configuration without exposing secrets."),
        tool(50, "developer", "Security checklist", "Review basic application security practices.")
    )

    fun toolsFor(sectionId: String): List<ToolDefinition> = allTools.filter { it.sectionId == sectionId }
}
