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
}
