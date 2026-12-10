package com.shahzad.intelligentai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicResearchIntentTest {
    @Test
    fun ordinaryFactualQuestionsUsePublicResearchWithoutAiKey() {
        assertTrue(PublicResearchIntent.shouldSearchPublicly("what is police"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("what is government"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("explain democracy in simple words"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("quantum entanglement and the measurement problem"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("why can complex systems behave unpredictably?"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("How does the internet work?"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("Explain photosynthesis"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("tell me full name of Pakistan"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("what is the official name of Pakistan"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("write an easy paragraph about Pakistan in Urdu"))
    }

    @Test
    fun romanUrduFactualQuestionsUsePublicResearch() {
        assertTrue(PublicResearchIntent.shouldSearchPublicly("algorithm kya hai"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("internet kaise kaam karta hai"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("Pakistan ka constitution kaise kaam karta hai"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("AI ke latest models kya hain"))
    }

    @Test
    fun broaderInformationRequestsUsePublicResearch() {
        assertTrue(PublicResearchIntent.shouldSearchPublicly("AI ke bare mein complete information chahiye"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("Pakistan ki history aur details batao"))
    }

    @Test
    fun greetingsAndCasualMessagesDoNotTriggerPublicSearch() {
        assertFalse(PublicResearchIntent.shouldSearchPublicly("hello"))
        assertFalse(PublicResearchIntent.shouldSearchPublicly("how are you?"))
        assertFalse(PublicResearchIntent.shouldSearchPublicly("thank you"))
        assertFalse(PublicResearchIntent.shouldSearchPublicly("write an easy message in Urdu"))
    }

    @Test
    fun explicitAndCurrentResearchStillTriggersSearch() {
        assertTrue(PublicResearchIntent.shouldSearchPublicly("search online for current Flutter release"))
        assertTrue(PublicResearchIntent.shouldSearchPublicly("latest admission deadline"))
    }

    @Test
    fun extractedAttachmentTextNeverGoesToPublicSearch() {
        assertFalse(PublicWebClient.canSearchPublicly(
            "Explain this file\nAttached content: private-notes.pdf\nExtracted file text: personal notes"
        ))
    }
}
