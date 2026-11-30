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
            return "Not Set • required API key missing"
        }
        if (sectionId == "visual") {
            if (localOnly) return "Active • on-device planner"
            if (requiredVaultKey != null && vault.has(requiredVaultKey)) return "Active • key saved; Gemini text request"
            return "Not Set • required API key missing"
        }
        if (sectionId == "developer") {
            if (localOnly) return "Active • on-device utility"
            if (requiredVaultKey != null && vault.has(requiredVaultKey)) return "Active • key saved; Gemini text request"
            return "Not Set • required API key missing"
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
        ToolSection("visual", "Visual Studio", "Image prompts, UI planning, diagrams, visual copy and quality review."),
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

        tool(31, "visual", "Image prompt builder", "Build a structured prompt for an external image-generation service.", listOf(ToolParameter("image_brief", "Subject, scene and intended result")), "Create a structured image prompt with subject, composition, lighting, style, background, output and constraints.", localOnly = true),
        tool(32, "visual", "Image style & composition planner", "Plan framing, focal point, lighting, depth and style.", listOf(ToolParameter("visual_brief", "Image purpose, subject and target platform")), "Produce a practical style and composition plan with framing, focal point, lighting, palette, depth and accessibility guidance.", localOnly = true),
        tool(33, "visual", "Image caption & alt-text generator", "Draft image descriptions from a supplied description; direct image upload/vision is not connected.", listOf(ToolParameter("image_description", "Describe the visible image content in text"), ToolParameter("purpose", "Short caption or accessibility alt text")), "Using only the supplied textual image description, produce a concise caption and factual alt text. Do not imply that you viewed an image file.", requiredVaultKey = "image_key"),
        tool(34, "visual", "UI layout & screen wireframe planner", "Plan screen hierarchy, sections and components.", listOf(ToolParameter("screen_requirements", "Screen purpose, user tasks and required content")), "Create a screen-by-screen wireframe plan with hierarchy, components, states, navigation and responsive behavior.", requiredVaultKey = "agent_key"),
        tool(35, "visual", "Color palette & theme token helper", "Suggest starter light/dark semantic color and spacing tokens.", listOf(ToolParameter("brand_or_theme_brief", "Brand mood, contrast needs and preferences")), "Generate starter light and dark theme tokens and explain semantic usage and contrast review.", localOnly = true),
        tool(36, "visual", "Icon & badge concept designer", "Define icon direction, badge labels, states and accessibility notes.", listOf(ToolParameter("icon_badge_brief", "Feature or status to represent")), "Create icon and badge concepts with label, shape, states and accessibility guidance.", localOnly = true),
        tool(37, "visual", "Diagram & flow chart text builder", "Turn process steps into Mermaid flowchart text.", listOf(ToolParameter("process_steps", "Ordered process steps, one per line")), "Convert the supplied process into clear Mermaid flowchart text; do not claim to render an image.", localOnly = true),
        tool(38, "visual", "Poster & thumbnail copywriter", "Draft short poster or thumbnail headlines and supporting copy.", listOf(ToolParameter("campaign_brief", "Topic, audience and key message")), "Write concise poster/thumbnail copy with a strong factual headline, supporting line and call to action.", requiredVaultKey = "agent_key"),
        tool(39, "visual", "Visual asset checklist maker", "Create a practical visual asset inventory and production checklist.", listOf(ToolParameter("project_brief", "Project, platforms and asset requirements")), "Create an organized asset checklist covering variants, formats, rights, accessibility and approvals.", localOnly = true),
        tool(40, "visual", "Visual quality & prompt reviewer", "Review a supplied prompt or visual plan for clarity and missing requirements.", listOf(ToolParameter("prompt_or_visual_plan", "Full prompt, design brief or visual plan")), "Review the supplied text for ambiguity, missing composition details, accessibility, consistency and unsupported claims.", requiredVaultKey = "agent_key"),

        tool(41, "developer", "Smart workflow & prompt router", "Prepare an ordered workflow and relevant tool sequence for a goal.", listOf(ToolParameter("goal", "Desired outcome, constraints and context")), "Turn the goal into a safe sequence: clarify outcome, gather inputs, select tools, check access, execute, validate and record.", localOnly = true),
        tool(42, "developer", "Multi-step task planner", "Break complex work into small verifiable steps.", listOf(ToolParameter("task", "Complex task or goal")), "Break the task into ordered steps with a completion check for each step.", localOnly = true),
        tool(43, "developer", "Context & memory summarizer", "Summarize supplied long conversation, notes or context.", listOf(ToolParameter("context", "Conversation, notes or source text"), ToolParameter("focus", "Important details to preserve")), "Summarize only the supplied context. Preserve decisions, constraints, open questions and next actions; do not invent memories.", requiredVaultKey = "agent_key"),
        tool(44, "developer", "Decision & pros/cons analyzer", "Compare two or more options using stated criteria.", listOf(ToolParameter("options", "Options and relevant facts"), ToolParameter("criteria", "Priorities, constraints and trade-offs")), "Compare options fairly using the supplied criteria. Separate facts from assumptions and explain trade-offs without inventing data.", requiredVaultKey = "agent_key"),
        tool(45, "developer", "Checklist & action-item generator", "Create practical action items and completion checks.", listOf(ToolParameter("goal", "Goal, deliverable or task")), "Create a concise actionable checklist with dependencies and verification steps.", localOnly = true),
        tool(46, "developer", "Quality & error reviewer", "Review supplied output, logic or draft for gaps.", listOf(ToolParameter("content", "Output, logic, draft or plan to review"), ToolParameter("criteria", "Expected behavior or quality criteria")), "Review only supplied material. List confirmed issues, possible risks, missing requirements and suggested corrections.", requiredVaultKey = "agent_key"),
        tool(47, "developer", "Format & structure converter", "Convert raw lines into a numbered list and simple table.", listOf(ToolParameter("raw_text", "Text with one item per line")), "Preserve the supplied items while formatting them into a clean numbered list and table.", localOnly = true),
        tool(48, "developer", "Follow-up & clarification helper", "Prepare concise clarification questions for incomplete requests.", listOf(ToolParameter("request", "Incomplete or ambiguous request")), "Identify missing details and ask only the most useful clarification questions. Do not assume unknown requirements.", requiredVaultKey = "agent_key"),
        tool(49, "developer", "Session recap & handoff notes", "Create a reusable session recap and next-step handoff template.", listOf(ToolParameter("session_notes", "Verified decisions, progress and open items")), "Prepare a handoff note with context, verified progress, open items, risks and next action. Do not claim access to chats not supplied.", localOnly = true),
        tool(50, "developer", "API Vault & readiness diagnostic", "Report whether local API Vault entries and private lock are set.", listOf(ToolParameter("diagnostic_scope", "Optional section or all Vault entries")), "Report saved/not-set states only. Never reveal secret values or claim provider validity from local storage.", localOnly = true)
    )

    fun toolsFor(sectionId: String): List<ToolDefinition> = allTools.filter { it.sectionId == sectionId }
}
