package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRegistryCoverageTest {
    @Test
    fun registryContainsExactlyOneDefinitionForEveryToolNumber() {
        val numbers = ToolRegistry.allTools.map { it.number }.sorted()
        assertEquals((1..104).toList(), numbers)
        assertEquals(104, ToolRegistry.allTools.map { it.id }.distinct().size)
    }

    @Test
    fun everyToolHasANameDescriptionAndExecutableInstruction() {
        ToolRegistry.allTools.forEach { tool ->
            assertTrue("Tool ${tool.number} has a blank name", tool.name.isNotBlank())
            assertTrue("Tool ${tool.number} has a blank description", tool.description.isNotBlank())
            assertTrue("Tool ${tool.number} has no parameters", tool.parameters.isNotEmpty())
            assertTrue("Tool ${tool.number} generated an empty prompt", tool.buildPrompt("sample input").isNotBlank())
        }
    }

    @Test
    fun advancedReasoningToolsUseTheAiExecutionPath() {
        val advanced = setOf(89, 92, 93, 95, 97, 98, 99, 100, 101, 103, 104)
        advanced.forEach { number ->
            val tool = ToolRegistry.allTools.first { it.number == number }
            assertTrue("Advanced tool $number must use the AI-capable path", !tool.localOnly)
            assertEquals("agent_key", tool.requiredVaultKey)
        }
    }

    @Test
    fun allLocalOnlyToolsAreMarkedAsLocalWithoutAProviderKeyRequirement() {
        ToolRegistry.allTools.filter { it.localOnly }.forEach { tool ->
            assertEquals("Local tool ${tool.number} must not require a provider key", null, tool.requiredVaultKey)
        }
    }
}
