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
    fun understandsPakistanAsAStandalonePrompt() {
        val answer = GeneralKnowledgeEngine.answer("Pakistan", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("country in South Asia"))
    }

    @Test
    fun understandsPakistanMeansAsANameMeaningRequest() {
        val answer = GeneralKnowledgeEngine.answer("Pakistan means", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Land of the Pure"))
    }

    @Test
    fun understandsRomanUrduPakistanMeaningPrompt() {
        val answer = GeneralKnowledgeEngine.answer("Pakistan ka matlab", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Land of the Pure"))
    }

    @Test
    fun normalizesContractionsForPublicSearch() {
        assertTrue(InternetAssistant.cleanQuery("what's Science?").equals("Science", ignoreCase = true))
        assertTrue(InternetAssistant.cleanQuery("what is Pakistan?").equals("Pakistan", ignoreCase = true))
    }

    @Test
    fun understandsWhatsScienceWithContraction() {
        val answer = GeneralKnowledgeEngine.answer("what's Science?", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("systematic study"))
    }

    @Test
    fun understandsScienceAsAStandalonePrompt() {
        val answer = GeneralKnowledgeEngine.answer("Science", "English")
        assertNotNull(answer)
        assertTrue(answer!!.contains("observation"))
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
