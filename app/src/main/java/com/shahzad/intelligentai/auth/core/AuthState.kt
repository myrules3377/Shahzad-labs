package com.shahzad.intelligentai.auth.core

sealed interface AuthState {
    data object Idle : AuthState
    data class Editing(val identity: String = "") : AuthState
    data class Pending(val step: PendingAuthStep) : AuthState
    data class Failed(val error: AuthError) : AuthState
    data class Locked(val unlockAtEpochMillis: Long?) : AuthState
    data object Offline : AuthState
    data class Complete(val session: AuthSessionSnapshot) : AuthState
}

enum class PendingAuthStep {
    PHONE_VERIFICATION,
    PASSKEY,
    DEVICE_BIOMETRIC,
    ADMIN_SSO,
    HARDWARE_SECURITY_KEY,
    ADMIN_OTP,
    ACCOUNT_RECOVERY
}
