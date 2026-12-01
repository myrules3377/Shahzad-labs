package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AgentToolBindingTest {
    @Test
    fun registryContainsAll104UniqueToolNumbers() {
        val tools = ToolRegistry.allTools
        assertEquals(104, tools.size)
        assertEquals((1..104).toSet(), tools.map { it.number }.toSet())
        assertEquals(104, tools.map { it.id }.distinct().size)
        assertEquals((1..104).toSet(), SmartToolRouter.boundToolNumbers())
    }

    @Test
    fun genericQuestionsRemainOnTheMainAgentQaRoute() {
        val route = SmartToolRouter.select("What is police?")
        assertNotNull(route)
        assertEquals(5, route!!.tool.number)
    }

    @Test
    fun specialistToolCanBeRoutedByTheAgent() {
        val route = SmartToolRouter.select("Please create SRT subtitles from these lines")
        assertNotNull(route)
        assertEquals(24, route!!.tool.number)
    }
}
