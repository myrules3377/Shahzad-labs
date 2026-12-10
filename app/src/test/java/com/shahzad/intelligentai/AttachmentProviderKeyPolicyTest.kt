package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentProviderKeyPolicyTest {
    @Test
    fun imageAttachmentUsesDedicatedImageKeyEvenOnGeneralQuestionRoute() {
        assertEquals(
            "image_key",
            AttachmentProviderKeyPolicy.keyNameFor(
                toolRequiredVaultKey = "agent_key",
                hasImageAttachment = true,
                hasImageKey = true,
                hasAgentKey = false
            )
        )
    }

    @Test
    fun imageAttachmentFallsBackToGeneralAgentKeyWhenImageKeyIsMissing() {
        assertEquals(
            "agent_key",
            AttachmentProviderKeyPolicy.keyNameFor(
                toolRequiredVaultKey = "image_key",
                hasImageAttachment = true,
                hasImageKey = false,
                hasAgentKey = true
            )
        )
    }

    @Test
    fun nonImageRequestsKeepTheSelectedToolsRequiredKey() {
        assertEquals(
            "audio_key",
            AttachmentProviderKeyPolicy.keyNameFor(
                toolRequiredVaultKey = "audio_key",
                hasImageAttachment = false,
                hasImageKey = true,
                hasAgentKey = true
            )
        )
    }

    @Test
    fun imageWithoutLocalVisionKeysCanStillUseManagedGatewayOrHonestFallback() {
        assertEquals(
            "agent_key",
            AttachmentProviderKeyPolicy.keyNameFor(
                toolRequiredVaultKey = null,
                hasImageAttachment = true,
                hasImageKey = false,
                hasAgentKey = false
            )
        )
    }

    @Test
    fun screenshotUsesConfiguredImageModelWithDedicatedImageKey() {
        assertEquals(
            "gemini-vision-custom",
            AttachmentProviderKeyPolicy.modelNameFor(
                hasImageAttachment = true,
                selectedKeyName = "image_key",
                imageModel = "gemini-vision-custom",
                agentModel = "gemini-text-custom"
            )
        )
    }

    @Test
    fun screenshotFallsBackToAgentModelWhenImageModelIsNotConfigured() {
        assertEquals(
            "gemini-text-custom",
            AttachmentProviderKeyPolicy.modelNameFor(
                hasImageAttachment = true,
                selectedKeyName = "image_key",
                imageModel = " ",
                agentModel = "gemini-text-custom"
            )
        )
    }

    @Test
    fun textRequestDoesNotUseImageModel() {
        assertEquals(
            "gemini-text-custom",
            AttachmentProviderKeyPolicy.modelNameFor(
                hasImageAttachment = false,
                selectedKeyName = "image_key",
                imageModel = "gemini-vision-custom",
                agentModel = "gemini-text-custom"
            )
        )
    }
}
