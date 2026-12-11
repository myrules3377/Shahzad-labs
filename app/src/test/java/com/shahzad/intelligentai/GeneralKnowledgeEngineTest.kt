package com.shahzad.intelligentai

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralKnowledgeEngineTest {
    @Test
    fun answersWhatIsPakistanOffline() {
        val answer = GeneralKnowledgeEngine.answer("What is Pakistan?", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("country in South Asia"))
        assertTrue(answer.contains("Islamabad"))
    }

    @Test
    fun answersFirstPrimeMinisterOfPakistanOffline() {
        val answer = GeneralKnowledgeEngine.answer("Who is the first prime minister of Pakistan?", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Liaquat Ali Khan"))
    }

    @Test
    fun correctsGovernorGeneralMisconceptionAboutUnitedStates() {
        val answer = GeneralKnowledgeEngine.answer("Who is the first general governor of America?", "English")
        assertNotNull(answer)
        val text = answer.orEmpty()
        assertTrue(text.contains("does not have a Governor-General"))
        assertTrue(text.contains("George Washington"))
    }

    @Test
    fun respondsNaturallyToCompliments() {
        val answer = GeneralKnowledgeEngine.answer("Good job, you are great!", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Thank you"))
    }

    @Test
    fun answersFirstGovernorGeneralOfPakistan() {
        val answer = GeneralKnowledgeEngine.answer("Who was the first Governor-General of Pakistan?", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Muhammad Ali Jinnah"))
    }
}
