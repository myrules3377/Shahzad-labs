package com.shahzad.intelligentai

/** Selects the local algorithm path only when neither a local key nor managed gateway exists. */
internal object ApiKeyFreeFallbackPolicy {
    fun shouldUseAlgorithms(apiKey: String?, managedGatewayAvailable: Boolean = false): Boolean =
        apiKey.isNullOrBlank() && !managedGatewayAvailable
}
