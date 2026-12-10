package com.shahzad.intelligentai.auth.core

/** Safe presentation errors; never reveal whether an account identifier exists. */
enum class AuthError(val userMessage: String) {
    INVALID_CREDENTIALS("The supplied sign-in details could not be verified."),
    RATE_LIMITED("Too many attempts. Please wait before trying again."),
    ACCOUNT_LOCKED("Access is temporarily locked. Follow the recovery instructions."),
    NETWORK_UNAVAILABLE("You are offline. Check your connection and retry."),
    CHALLENGE_EXPIRED("The verification challenge has expired. Start again."),
    VERIFICATION_FAILED("Verification could not be completed."),
    NOT_CONFIGURED("This authentication method is not configured yet."),
    NOT_IMPLEMENTED("This authentication method is not implemented."),
    SERVER_REJECTED("The authentication service could not complete the request."),
    UNKNOWN("Authentication could not be completed.")
}
