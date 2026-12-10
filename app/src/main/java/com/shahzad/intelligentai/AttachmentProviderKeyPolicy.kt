package com.shahzad.intelligentai

/**
 * Selects the credential that actually supports the request payload.
 * Image attachments prefer the dedicated image key, then the general Agent key.
 * This decision is independent of the text-intent route selected by SmartToolRouter.
 */
internal object AttachmentProviderKeyPolicy {
    fun keyNameFor(
        toolRequiredVaultKey: String?,
        hasImageAttachment: Boolean,
        hasImageKey: Boolean,
        hasAgentKey: Boolean
    ): String = when {
        hasImageAttachment && hasImageKey -> "image_key"
        hasImageAttachment && hasAgentKey -> "agent_key"
        else -> toolRequiredVaultKey ?: "agent_key"
    }

    fun modelNameFor(
        hasImageAttachment: Boolean,
        selectedKeyName: String,
        imageModel: String?,
        agentModel: String?
    ): String {
        val selected = if (hasImageAttachment && selectedKeyName == "image_key") imageModel else null
        return selected?.takeIf { it.isNotBlank() }
            ?: agentModel?.takeIf { it.isNotBlank() }
            ?: "gemini-3.5-flash-lite"
    }
}
