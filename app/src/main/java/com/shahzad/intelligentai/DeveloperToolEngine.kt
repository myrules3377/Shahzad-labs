package com.shahzad.intelligentai

/**
 * On-device text utilities for Shahzad premium developer/agent tools.
 * Outputs are planning aids, not claims that external actions were performed.
 */
object DeveloperToolEngine {
    fun workflow(input: String): String {
        requireInput(input)
        val routingText = input.lowercase()
            .replace("workflow", "").replace("tool sequence", "")
            .replace("prompt router", "").replace("route my task", "")
        val match = SmartToolRouter.select(routingText)?.takeIf { it.tool.number != 41 }
        val firstTool = if (match != null) {
            val section = ToolRegistry.sections.firstOrNull { it.id == match.tool.sectionId }?.title ?: match.tool.sectionId
            "First relevant tool: #${match.tool.number} ${match.tool.name} (Section: $section)."
        } else {
            "First relevant tool: Not Set — goal ko aur specific karein; no confident match found."
        }
        return """SMART WORKFLOW & PROMPT ROUTER
Goal: $input
$firstTool

Suggested sequence:
1. Confirm the goal, expected result and acceptance criteria.
2. Gather required inputs, files, permissions and constraints.
3. Start with the relevant tool identified above; check its API Vault status.
4. Complete one step at a time and inspect each result.
5. Use Tool 45 (Checklist & action-item generator) to track remaining work.
6. Use Tool 46 (Quality & error reviewer) when an AI review is needed; Agent & Text API key is required.
7. Validate the final result and record limitations and next action.

This is a suggested sequence only; no external action is performed automatically."""
    }

    fun taskPlan(input: String): String {
        requireInput(input)
        val lines = input.lines().map { it.trim() }.filter { it.isNotBlank() }
        val tasks = if (lines.size > 1) lines else listOf(
            "Define the exact outcome and success criteria",
            "Gather required information, files and permissions",
            "Break the work into small ordered tasks",
            "Complete and verify each task",
            "Review the final result and document limitations"
        )
        return buildString {
            appendLine("MULTI-STEP TASK PLAN")
            appendLine("Goal: $input")
            tasks.take(15).forEachIndexed { index, task ->
                appendLine("${index + 1}. $task")
                appendLine("   Check: confirm the step is complete before continuing.")
            }
        }
    }

    fun actionChecklist(input: String): String {
        requireInput(input)
        return """CHECKLIST & ACTION ITEMS
Goal: $input

[ ] Confirm the expected result and deadline.
[ ] Gather required inputs, files and access.
[ ] Identify dependencies and risks.
[ ] Complete the first actionable step.
[ ] Verify each result against the requirements.
[ ] Resolve errors or record blockers.
[ ] Review the final output.
[ ] Record completion and remaining follow-ups."""
    }

    fun convertFormat(input: String): String {
        requireInput(input)
        val lines = input.lines().map { it.trim() }.filter { it.isNotBlank() }
        return buildString {
            appendLine("STRUCTURED LIST")
            lines.forEachIndexed { i, line -> appendLine("${i + 1}. $line") }
            appendLine()
            appendLine("TABLE")
            appendLine("| # | Item |")
            appendLine("|---|---|")
            lines.forEachIndexed { i, line -> appendLine("| ${i + 1} | ${line.replace("|", "\\|")} |") }
        }
    }

    fun handoff(input: String): String {
        val context = input.trim().ifBlank { "No session notes supplied." }
        return """SESSION RECAP & HANDOFF
Context provided: $context

Completed: [add verified completed work]
Current state: [describe the confirmed state]
Open items: [list unfinished work]
Risks / limitations: [record known constraints]
Next action: [one concrete next step]
Required access or keys: [list names only; never include secret values]

This is a handoff template based only on the supplied context."""
    }

    fun vaultDiagnostic(vault: SecureVault): String {
        val keys = listOf(
            "Agent & Text API" to "agent_key",
            "Picture & Image API" to "image_key",
            "Audio & Voice API" to "audio_key",
            "Video & Translation API" to "video_key",
            "GitHub & Build API" to "github_token"
        )
        return buildString {
            appendLine("SHAHZAD PREMIUM — API VAULT READINESS")
            keys.forEach { (label, key) ->
                val state = vault.entryStatus(key)
                appendLine("$label: $state")
            }
            appendLine("Security & Private Lock: ${if (vault.pinEnabled()) "Active" else "Not Set"}")
            appendLine()
            appendLine("No secret values are read into this report or displayed.")
            appendLine("Saved locally does not confirm that a provider key/token is valid.")
        }
    }

    private fun requireInput(input: String) {
        require(input.isNotBlank()) { "Required input missing. Goal ya text enter karein." }
    }
}
