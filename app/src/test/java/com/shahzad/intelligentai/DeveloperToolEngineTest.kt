package com.shahzad.intelligentai

import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperToolEngineTest {
    @Test
    fun workflowDoesNotClaimToPerformExternalActions() {
        val result = DeveloperToolEngine.workflow("route my task: make a study summary")
        assertTrue(result.contains("Suggested sequence"))
        assertTrue(result.contains("no external action is performed automatically"))
    }

    @Test
    fun taskPlanUsesUserSuppliedSteps() {
        val result = DeveloperToolEngine.taskPlan("Collect requirements\nBuild prototype\nTest result")
        assertTrue(result.contains("1. Collect requirements"))
        assertTrue(result.contains("2. Build prototype"))
        assertTrue(result.contains("3. Test result"))
    }

    @Test
    fun formatConverterEscapesMarkdownTableSeparators() {
        val result = DeveloperToolEngine.convertFormat("Name | Value\nSecond item")
        assertTrue(result.contains("Name \\| Value"))
        assertTrue(result.contains("| 2 | Second item |"))
    }

    @Test
    fun handoffClearlyMarksUnknownFieldsInsteadOfInventingProgress() {
        val result = DeveloperToolEngine.handoff("Project status")
        assertTrue(result.contains("[add verified completed work]"))
        assertTrue(result.contains("never include secret values"))
    }
}
