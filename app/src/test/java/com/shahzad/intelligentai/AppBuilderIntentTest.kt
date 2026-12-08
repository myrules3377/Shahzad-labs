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
    fun keepsInformationalQuestionsInNormalChat() {
        assertFalse(AppBuilderIntent.isBuildRequest("What is a calculator?"))
        assertFalse(AppBuilderIntent.isBuildRequest("Explain how a mobile app works"))
        assertFalse(AppBuilderIntent.isBuildRequest("What is app development?"))
    }
}
