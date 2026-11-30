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
    val studyInstruction: String? = null
) {
    fun statusLabel(vault: SecureVault): String =
        if (sectionId == "study") {
            if (vault.has("agent_key")) "AI-ready • Gemini key saved" else "Needs Agent & Text API key"
        } else "Planned • integration not connected"

    fun buildPrompt(userInput: String): String {
        val instruction = studyInstruction ?: "Help with the user's request."
        return """You are Shahzad premium's study and writing assistant.
Task: $instruction
Requirements: Be accurate, clear, age-appropriate, and distinguish facts from uncertainty.
User input:
$userInput"""
    }
}

object ToolRegistry {
    val sections = listOf(
        ToolSection("study", "Study & Writing", "Learning, writing and language tools."),
        ToolSection("code", "VIP Code", "Code understanding, change history and build workflow tools."),
        ToolSection("media", "Media", "Image, audio, video and translation tool slots."),
        ToolSection("productivity", "Productivity", "Planning, notes and personal workflow tool slots."),
        ToolSection("developer", "Developer", "Research, integrations and advanced developer tool slots.")
    )

    private fun tool(
        number: Int, section: String, name: String, description: String,
        parameters: List<ToolParameter> = listOf(ToolParameter("input", "Text or context")),
        instruction: String? = null
    ) = ToolDefinition("tool_$number", number, section, name, description, parameters, instruction)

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

        tool(11, "code", "Codebase reader", "Review supplied code or a selected file's contents.", listOf(context, ToolParameter("file_path", "Repository-relative file path"))),
        tool(12, "code", "Bug explainer", "Explain a supplied error and likely causes.", listOf(context, ToolParameter("error", "Exact error text"))),
        tool(13, "code", "Targeted code editor", "Prepare a narrowly scoped code change proposal.", listOf(context, ToolParameter("file_path", "Target file"), ToolParameter("change", "Requested edit"))),
        tool(14, "code", "Feature adder", "Plan and specify a feature implementation.", listOf(context, ToolParameter("feature", "Feature requirements"))),
        tool(15, "code", "Cancelled / removed code archive", "Define an audit record for removed or cancelled code.", listOf(context, ToolParameter("reason", "Why code was removed or cancelled"))),
        tool(16, "code", "Added changes log", "Define an audit record for newly added code.", listOf(context, ToolParameter("commit", "Commit or change reference"))),
        tool(17, "code", "Diff summary", "Summarize a supplied Git diff.", listOf(context, ToolParameter("diff", "Unified diff text"))),
        tool(18, "code", "Rollback snapshot", "Describe a reviewed rollback snapshot and its target.", listOf(context, ToolParameter("snapshot", "Snapshot or commit identifier"))),
        tool(19, "code", "Build checker", "Inspect supplied build output and report errors.", listOf(context, ToolParameter("build_log", "Build output or log"))),
        tool(20, "code", "Release notes", "Draft release notes from supplied changes.", listOf(context, ToolParameter("changes", "Change list or commit summaries"))),

        tool(21, "media", "Image prompt builder", "Prepare a clear image-generation prompt."),
        tool(22, "media", "Image configuration", "Review image API configuration."),
        tool(23, "media", "Audio transcription", "Prepare audio transcription input."),
        tool(24, "media", "Voice output", "Prepare text for voice synthesis."),
        tool(25, "media", "Video metadata", "Describe supported video metadata."),
        tool(26, "media", "Video preview", "Open a direct video URL in the app player."),
        tool(27, "media", "Video download", "Download a user-provided direct media URL."),
        tool(28, "media", "Subtitle formatter", "Format supplied subtitle text."),
        tool(29, "media", "Media translator", "Prepare media text for translation."),
        tool(30, "media", "Media format helper", "Explain common media formats."),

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
