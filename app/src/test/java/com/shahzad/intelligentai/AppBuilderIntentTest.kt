package com.shahzad.intelligentai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBuilderIntentTest {
    @Test
    fun detectsCreationRequestsWithoutGitHubVocabulary() {
        assertTrue(AppBuilderIntent.isBuildRequest("Make me a calculator app"))
        assertTrue(AppBuilderIntent.isBuildRequest("I want a school timetable app"))
        assertTrue(AppBuilderIntent.isBuildRequest("Create a student portal"))
    }

    @Test
    fun requirementsNeedPurposePlatformAndFeatures() {
        assertFalse(AppBuilderIntent.requirementsComplete("A calculator", "", "Add"))
        assertFalse(AppBuilderIntent.requirementsComplete("Short", "Android", "Basic"))
        assertTrue(AppBuilderIntent.requirementsComplete(
            "A calculator for school students", "Android", "Basic arithmetic and history"
        ))
    }

    @Test
    fun confirmationReceiptDoesNotClaimExecution() {
        val receipt = AppBuilderIntent.approvedPlanJson(
            "Make a calculator app", "A calculator for school students",
            "Android", "Basic arithmetic and history"
        )
        assertTrue(receipt.optBoolean("userConfirmed"))
        assertFalse(receipt.optBoolean("executionStarted"))
    }

    @Test
    fun keepsInformationalQuestionsInNormalChat() {
        assertFalse(AppBuilderIntent.isBuildRequest("What is a calculator?"))
        assertFalse(AppBuilderIntent.isBuildRequest("Explain how a mobile app works"))
        assertFalse(AppBuilderIntent.isBuildRequest("What is app development?"))
    }
}
