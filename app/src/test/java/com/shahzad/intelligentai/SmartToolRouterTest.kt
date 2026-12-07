package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SmartToolRouterTest {
    @Test
    fun generalQuestionFallsBackToQAndAInsteadOfClarification() {
        val route = SmartToolRouter.select("what is police")
        assertNotNull(route)
        assertEquals(5, route?.tool?.number)
    }

    @Test
    fun multiQuestionMessageUsesGeneralQAndAFlow() {
        val route = SmartQuestionAnalyzer.analyze("What is police? How do police help communities?")
        assertNotNull(route)
        assertEquals(5, route?.tool?.number)
    }
}
