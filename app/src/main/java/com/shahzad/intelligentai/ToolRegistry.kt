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
        if (sectionId == "library" && number in 51..60) return "Available • searches locally saved and indexed study files"
        if (sectionId == "library" && number in 61..80) {
            val state = vault.entryStatus("agent_key")
            return if (state.startsWith("Not Set")) "Not Set • AI key required" else if (state.startsWith("Error")) state else "Configured • key saved; provider validation pending"
        }
        if (sectionId == "media" && number == 23) {
            val state = vault.entryStatus("audio_key")
            return when {
                state.startsWith("Not Set") -> "Not Set • Audio API key required"
                state.startsWith("Error") -> state
                else -> "Active • Audio API key saved; provider validation pending"
            }
        }
        if (sectionId == "algorithms" && number in setOf(89, 92, 93, 95, 97, 98, 99, 100, 101, 103, 104)) {
            val state = vault.entryStatus("agent_key")
            return when {
                state.startsWith("Error") -> state
                state.startsWith("Not Set") && !vault.has("session_access_token") ->
                    "Active • API-free fallback available; AI key improves deeper reasoning"
                vault.has("session_access_token") ->
                    "Active • signed-in AI gateway session saved; server validates each request"
                else -> "Active • AI key saved; provider validation pending"
            }
        }
        if (localOnly) return if (sectionId == "visual") "Active • on-device planner" else "Active • on-device utility"
        val keyName = requiredVaultKey ?: if (sectionId == "study" || sectionId == "code") "agent_key" else null
        if (sectionId == "visual" && number == 33) {
            val imageState = vault.entryStatus("image_key")
            return when {
                imageState.startsWith("Error") -> imageState
                imageState.startsWith("Not Set") -> "Not Set • Image API key required"
                else -> "Active • Image API key saved; provider validation pending"
            }
        }
        if (keyName == null) return "Not Set • integration pending"
        return when {
            vault.entryStatus(keyName).startsWith("Error") && !vault.has("session_access_token") -> vault.entryStatus(keyName)
            vault.entryStatus(keyName).startsWith("Not Set") && !vault.has("session_access_token") -> "Not Set • required API key missing"
            vault.has("session_access_token") -> "Active • signed-in gateway session saved; server validates each request"
            else -> "Active • key saved locally; provider validation pending"
        }
    }

    fun buildPrompt(userInput: String): String {
        val instruction = studyInstruction ?: "Help with the user's request."
        return """You are Shahzad premium's AI assistant.
Task: $instruction
Requirements: Be accurate, clear, age-appropriate, and distinguish facts from uncertainty. First identify every distinct question in the user's message; if there are multiple questions, answer each one separately in the same order and do not silently skip any. Organize useful answers with visually distinct Markdown heading levels, bold key terms, a clearly labeled **Definition**, and a highlighted **Example** block (use a short blockquote or a clearly marked example section). Use readable spacing and concise numbered steps when helpful. Give a concise rationale and verifiable steps, not hidden chain-of-thought. Respect the user's saved or explicitly requested language.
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
        ToolSection("developer", "Developer", "Research, integrations and advanced developer tool slots."),
        ToolSection("library", "Library & Research", "Saved study files, deeper analysis and research workflows."),
        ToolSection("algorithms", "Algorithms & Logic", "Logical reasoning, puzzle solving, structured analysis and verification tools."),
        ToolSection("language", "Language & Translation", "Language commands, active-language persistence, translation and output verification.")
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
        tool(22, "media", "Audio/speech extractor", "Extract the audio track from a selected local video and save it as an M4A file.", listOf(ToolParameter("media_file", "Select a local video file")), "Extract the supported AAC audio track from the selected local video and save the output in the device Music library.", localOnly = true),
        tool(23, "media", "Speech-to-text transcriber", "Transcribe selected speech/audio using a compatible speech provider.", listOf(ToolParameter("audio_source", "Select audio/video up to 15 MB"), ToolParameter("language", "Optional spoken-language hint in the input field")), requiredVaultKey = "audio_key"),
        tool(24, "media", "Subtitle/SRT generator", "Convert transcript lines into timestamped SRT subtitles.", listOf(ToolParameter("transcript", "One subtitle line per line"), ToolParameter("seconds_per_line", "Optional first line: seconds_per_line=5 (1–30 seconds)")), "Format the supplied transcript as numbered SRT cues. If precise timings are not supplied, label generated timings as estimates.", localOnly = true),
        tool(25, "media", "Video translator", "Translate captions or scripts between Roman Urdu, Urdu and English.", listOf(ToolParameter("captions_or_script", "Original captions/script"), ToolParameter("target_language", "Roman Urdu, Urdu or English")), "Translate the supplied captions/script into the requested language. Preserve speaker labels, timestamps and meaning.", requiredVaultKey = "video_key"),
        tool(26, "media", "Voiceover/dubbing helper", "Prepare translated voiceover scripts and dubbing guidance.", listOf(ToolParameter("translated_script", "Approved translated script"), ToolParameter("voice_style", "Tone, pace and speaker notes")), "Prepare a voiceover-ready script with pronunciation notes, timing guidance and speaker labels. Do not claim audio was generated.", requiredVaultKey = "audio_key"),
        tool(27, "media", "Audio format/bitrate planner", "Suggest format and bitrate based on quality and file size.", listOf(ToolParameter("use_case", "Speech, music, small file or high quality")), "Recommend an audio format and bitrate based on the supplied use case and explain quality/file-size trade-offs.", localOnly = true),
        tool(28, "media", "Thumbnail/frame extractor", "Extract and save a thumbnail frame from a selected local video.", listOf(ToolParameter("video_file", "Select a local video file"), ToolParameter("timestamp", "Seconds (12), MM:SS or HH:MM:SS; blank means opening frame")), "Extract a frame from the selected video at the requested timestamp (or the opening frame when omitted) and save it as a JPEG image.", localOnly = true),
        tool(29, "media", "Media metadata inspector", "Inspect media duration, dimensions, MIME type and source details.", listOf(ToolParameter("media_source", "Local media URI or direct media URL")), "Explain which metadata can be read from the provided media source and distinguish unknown values from measured values.", localOnly = true),
        tool(30, "media", "Bilingual script/caption aligner", "Align original and translated caption lines side by side.", listOf(ToolParameter("original_lines", "Original caption lines"), ToolParameter("translated_lines", "Translated caption lines")), "Align original and translated lines in a two-column table. Preserve order and flag unmatched or ambiguous lines.", requiredVaultKey = "video_key"),

        tool(31, "visual", "Image prompt builder", "Build a structured prompt for an external image-generation service.", listOf(ToolParameter("image_brief", "Subject, scene and intended result")), "Create a structured image prompt with subject, composition, lighting, style, background, output and constraints.", localOnly = true),
        tool(32, "visual", "Image style & composition planner", "Plan framing, focal point, lighting, depth and style.", listOf(ToolParameter("visual_brief", "Image purpose, subject and target platform")), "Produce a practical style and composition plan with framing, focal point, lighting, palette, depth and accessibility guidance.", localOnly = true),
        tool(33, "visual", "Image caption & alt-text generator", "Analyze a selected image and draft a concise caption plus factual accessibility alt text.", listOf(ToolParameter("image", "Select an image file"), ToolParameter("purpose", "Short caption or accessibility alt text")), "Analyze the attached image directly. Describe only clearly visible content; do not infer identity, sensitive traits or details that cannot be seen. Return a concise caption and useful factual alt text.", requiredVaultKey = "image_key"),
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
        tool(50, "developer", "API Vault & readiness diagnostic", "Report whether local API Vault entries and private lock are set.", listOf(ToolParameter("diagnostic_scope", "Optional section or all Vault entries")), "Report saved/not-set states only. Never reveal secret values or claim provider validity from local storage.", localOnly = true),
        tool(51, "library", "Saved study-file search", "Search only documents and notes saved in the local study library.", listOf(topic), "Search only the user's locally saved and indexed study files. Do not search public catalogues.", localOnly = true),
        tool(52, "library", "Saved book and PDF index", "Find locally saved book and PDF records; do not call public book services.", listOf(topic), "Search the user's saved book/PDF index only. Do not call public book catalogues.", localOnly = true),
        tool(53, "library", "Saved document details", "Show metadata saved by the user for a selected local document.", listOf(topic), "Present only metadata stored for the selected local document.", localOnly = true),
        tool(54, "library", "Saved notes search", "Search author names only inside saved notes and uploaded text.", listOf(topic), "Search author names inside the user's saved notes and text files.", localOnly = true),
        tool(55, "library", "Subject notes search", "Find saved notes and uploaded documents matching a subject keyword.", listOf(topic), "Return saved notes and text chunks that match the subject.", localOnly = true),
        tool(56, "library", "Local study resources finder", "Find local study documents and notes available on this device.", listOf(topic), "Search local study resources only; do not access public book catalogues.", localOnly = true),
        tool(57, "library", "Saved document text preview", "Show a short preview from locally indexed saved text chunks.", listOf(topic), "Show only text chunks already saved on this device; state when a PDF has not been text-extracted.", localOnly = true),
        tool(58, "library", "Study reference draft helper", "Prepare a draft reference using only bibliographic details supplied by the user.", listOf(topic), "Create a draft reference only from bibliographic details explicitly supplied by the user.", localOnly = true),
        tool(59, "library", "Reading plan builder", "Create a practical beginner-friendly reading and note-taking plan.", listOf(topic), "Create a realistic reading plan with comprehension checks and revision steps.", localOnly = true),
        tool(60, "library", "Saved document metadata inspector", "Inspect saved document metadata without external catalogue lookups.", listOf(topic), "Display only locally saved document metadata and mark missing fields as unavailable.", localOnly = true),
        tool(61, "library", "Deep concept analyzer", "Break a complex concept into claims, assumptions and implications.", listOf(topic, style), "Analyze the concept systematically. Separate evidence, assumptions, uncertainty and conclusions; do not expose private chain-of-thought. Provide a concise rationale instead.", requiredVaultKey = "agent_key"),
        tool(62, "library", "Critical thinking coach", "Evaluate arguments, evidence quality and alternative explanations.", listOf(topic, style), "Assess claims, evidence quality, counterarguments and limitations. Avoid unsupported certainty.", requiredVaultKey = "agent_key"),
        tool(63, "library", "Compare-and-synthesize researcher", "Synthesize two or more supplied sources or positions.", listOf(topic, context), "Compare the supplied sources, preserve attribution, identify agreement and disagreement, and do not invent citations.", requiredVaultKey = "agent_key"),
        tool(64, "library", "Evidence and claim checker", "Map factual claims to supplied evidence and confidence.", listOf(topic, context), "Create a claim/evidence table, flag unsupported claims and state what further evidence is needed. Do not claim external fact-checking unless sources are supplied.", requiredVaultKey = "agent_key"),
        tool(65, "library", "Root-cause analysis helper", "Structure a non-harmful technical or everyday problem investigation.", listOf(topic, context), "Use observable symptoms, hypotheses, tests and verification. Distinguish confirmed root cause from possible causes.", requiredVaultKey = "agent_key"),
        tool(66, "library", "Scenario and assumption analyst", "Explore safe scenarios and identify assumptions.", listOf(topic, style), "Build a small scenario matrix, identify assumptions and explain uncertainty without presenting speculation as fact.", requiredVaultKey = "agent_key"),
        tool(67, "library", "Structured problem solver", "Turn a complex question into a clear, verifiable solution outline.", listOf(topic, context), "Give a concise solution rationale, steps, checks and limitations. Do not reveal hidden chain-of-thought.", requiredVaultKey = "agent_key"),
        tool(68, "library", "Knowledge gap detector", "Identify missing information needed to answer a research question.", listOf(topic, context), "List known facts, missing facts, useful source types and the single most important next question.", requiredVaultKey = "agent_key"),
        tool(69, "library", "Research hypothesis builder", "Draft testable research questions and hypotheses.", listOf(topic, style), "Create neutral, testable research questions and hypotheses with measurable terms and ethical considerations.", requiredVaultKey = "agent_key"),
        tool(70, "library", "Study concept map planner", "Organize concepts and relationships into a learning map.", listOf(topic, context), "Create a hierarchical concept map in text with relationships and suggested revision order.", requiredVaultKey = "agent_key"),
        tool(71, "library", "Public web research planner", "Plan a source-led public research task.", listOf(topic, style), "Create a source plan prioritizing primary and authoritative public sources; distinguish what has not yet been searched.", requiredVaultKey = "agent_key"),
        tool(72, "library", "Source credibility reviewer", "Review source type, author, date, evidence and conflicts.", listOf(topic, context), "Evaluate only source details supplied. Explain credibility indicators and unresolved questions; do not claim to have opened unseen links.", requiredVaultKey = "agent_key"),
        tool(73, "library", "Research brief writer", "Create a concise brief from supplied sources and notes.", listOf(topic, context), "Write an attributed research brief with scope, findings, limitations and source list based only on supplied material.", requiredVaultKey = "agent_key"),
        tool(74, "library", "Multilingual glossary builder", "Build a topic glossary across English, Urdu and Roman Urdu.", listOf(topic, style), "Create a glossary with plain-language definitions and clearly labelled translations or transliterations; flag uncertain equivalents.", requiredVaultKey = "agent_key"),
        tool(75, "library", "Roman Urdu style assistant", "Rewrite supplied text in clear, consistent Roman Urdu.", listOf(topic, style), "Write natural Roman Urdu, preserve meaning and names, avoid unnecessary Urdu script, and explain any ambiguous terms.", requiredVaultKey = "agent_key"),
        tool(76, "library", "Language tone matcher", "Adapt explanation style to the requested language and reading level.", listOf(topic, style), "Match the explicitly requested language and reading level. Preserve technical terms with brief explanations.", requiredVaultKey = "agent_key"),
        tool(77, "library", "Research question refiner", "Turn a broad topic into a focused research question.", listOf(topic, style), "Refine the topic into a focused, neutral question with scope, key terms and boundaries.", requiredVaultKey = "agent_key"),
        tool(78, "library", "Research workflow agent planner", "Plan a research workflow with checkpoints and source validation.", listOf(topic, context), "Create a workflow covering query refinement, public-source search, source checking, synthesis and final verification. This planner does not run external searches by itself.", requiredVaultKey = "agent_key"),
        tool(79, "library", "Research notes synthesizer", "Turn supplied reading notes into an organized synthesis.", listOf(topic, context), "Synthesize supplied notes into themes, supporting evidence, disagreements and open questions without adding unsupported facts.", requiredVaultKey = "agent_key"),
        tool(80, "library", "Learning and research mentor", "Create a guided learning path with milestones and review questions.", listOf(topic, style), "Build a beginner-friendly learning path with milestones, practice prompts and knowledge checks. Keep explanations age-appropriate.", requiredVaultKey = "agent_key"),
        tool(81, "language", "Target Language Command Detector", "Detect and save an explicit reply-language instruction.", listOf(topic), "Detect a target language command and save it for this chat.", localOnly = true),
        tool(82, "language", "Active Language State Enforcer", "Show the language currently saved for this chat.", listOf(topic), "Read the active chat language preference.", localOnly = true),
        tool(83, "language", "Multi-language Translator", "Translate supplied text into the saved reply language.", listOf(topic, style), "Translate supplied text into the selected language while preserving meaning.", localOnly = true),
        tool(84, "language", "Output Language Verifier & Rewriter", "Check whether supplied text matches the selected language and rewrite if needed.", listOf(topic), "Verify the output language against the saved preference and translate if it does not match.", localOnly = true),
        tool(85, "language", "Tone & Clarity Polisher", "Clean spacing and improve readable formatting.", listOf(topic, style), "Polish supplied text for clarity and consistent formatting without changing meaning.", localOnly = true),
        tool(86, "algorithms", "Simple-to-Logical Question Converter", "Turn an ordinary question into clear analytical questions.", listOf(topic), "Convert a broad question into definition, why, how, evidence, assumptions and example questions.", localOnly = true),
        tool(87, "algorithms", "What / Why / How Information Structurer", "Organize supplied text into a clear information structure.", listOf(topic), "Extract what, why, how and key points only when supported by supplied text; mark gaps instead of guessing.", localOnly = true),
        tool(88, "algorithms", "Human Psychology & Bias Literacy", "Explain common cognitive biases for awareness and critical thinking.", listOf(topic), "Explain cognitive biases and persuasion patterns for recognition and media literacy, not manipulation.", localOnly = true),
        tool(89, "algorithms", "Logic & Argument Mapper", "Map premises, evidence, conclusions and assumptions.", listOf(topic), "Organize a supplied argument and list evidence checks, assumptions and alternative explanations without claiming proof.", requiredVaultKey = "agent_key"),
        tool(90, "algorithms", "Context & Thread Memory Weaver", "Organize the context and decisions explicitly supplied in this chat into a reusable thread brief.", listOf(topic, context), "Create a compact context map with goal, known facts, decisions, constraints, open questions and next checkpoint. Use only the context supplied; never claim access to hidden or unsupplied chats.", localOnly = true),
        tool(91, "study", "Study & Exam Quick-Synthesizer", "Turn a subject or supplied notes into a quick exam-focused study sheet.", listOf(topic, style), "Create a concise exam sheet: core definition, key facts, stepwise explanation, common confusion, one example and 3 self-check questions. Clearly mark missing source details.", localOnly = true),
        tool(92, "algorithms", "Smart Follow-Up & Next-Step Builder", "Identify the most useful follow-up question and practical next action.", listOf(topic, context), "Return the current state, the single most useful follow-up question, and 2-4 concrete next actions. Do not ask for details already present.", requiredVaultKey = "agent_key"),
        tool(93, "algorithms", "Classic Logic Puzzle Solver", "Solve classic deduction puzzles with a concise explanation.", listOf(topic), "Solve the puzzle using explicit constraints and a short verifiable explanation. If information is insufficient, state exactly what is missing.", requiredVaultKey = "agent_key"),
        tool(94, "algorithms", "Three Switches & Three Bulbs Solver", "Explain the classic three-switch and three-bulb puzzle.", listOf(topic), "Explain the standard one-visit solution using the difference between a lit bulb and a recently switched-off warm bulb. State assumptions and the final mapping logic clearly.", localOnly = true),
        tool(95, "algorithms", "Truth-Teller & Liar Logic Solver", "Analyze truth-teller, liar and conditional statement puzzles.", listOf(topic), "Represent each statement as a truth assumption, test cases consistently, eliminate contradictions and show the surviving assignment. Do not guess when the puzzle is underspecified.", requiredVaultKey = "agent_key"),
        tool(96, "algorithms", "Number & Pattern Reasoning Solver", "Analyze number, letter and sequence puzzles.", listOf(topic), "Check simple arithmetic, alternating, positional and recurrence patterns. Give the simplest supported rule and mention if multiple rules fit.", localOnly = true),
        tool(97, "algorithms", "Constraint & Arrangement Puzzle Planner", "Organize seating, ordering, matching and scheduling puzzles.", listOf(topic), "Extract entities, slots, hard constraints and exclusions. Build a small constraint table and derive only conclusions forced by the clues.", requiredVaultKey = "agent_key"),
        tool(98, "algorithms", "Probability & Conditional Reasoning Coach", "Explain probability puzzles and conditional reasoning.", listOf(topic), "Define the sample space, distinguish independent from dependent events, show the relevant probability relationship and state assumptions.", requiredVaultKey = "agent_key"),
        tool(99, "algorithms", "Lateral Thinking Puzzle Coach", "Solve lateral-thinking riddles without confusing assumptions with facts.", listOf(topic), "List the assumptions in the wording, identify plausible interpretations, test them against every clue and give the least-assumptive solution. Flag ambiguity.", requiredVaultKey = "agent_key"),
        tool(100, "algorithms", "Multi-Step Task Decomposer", "Break a complex request into ordered, checkable stages.", listOf(topic, context), "Produce goal, prerequisites, ordered steps, checkpoints, risks and completion criteria. Keep the first action immediately usable.", requiredVaultKey = "agent_key"),
        tool(101, "algorithms", "Answer Quality & Contradiction Checker", "Review a draft for unsupported claims, contradictions and missing qualifications.", listOf(topic, context), "Separate supported statements, unsupported claims, internal contradictions and missing context. Suggest minimal corrections without inventing facts.", requiredVaultKey = "agent_key"),
        tool(102, "algorithms", "Fast Explanation Compressor", "Compress a long explanation into a clean, accurate short answer.", listOf(topic, style), "Return a one-line answer, 3 key points and one simple example. Preserve essential caveats and do not remove critical qualifications.", localOnly = true),
        tool(103, "algorithms", "Compare & Decision Matrix", "Compare options against explicit criteria in a compact matrix.", listOf(topic, context), "Create a comparison table using only stated criteria and evidence. Mark unknown values as unknown; give a conditional recommendation.", requiredVaultKey = "agent_key"),
        tool(104, "algorithms", "Edge-Case & Assumption Auditor", "Find hidden assumptions, boundary cases and failure conditions.", listOf(topic, context), "List key assumptions, boundary cases, possible failure modes and simple verification checks. Prioritize the most consequential cases.", requiredVaultKey = "agent_key")

    )

    fun toolsFor(sectionId: String): List<ToolDefinition> = allTools.filter { it.sectionId == sectionId }
}
