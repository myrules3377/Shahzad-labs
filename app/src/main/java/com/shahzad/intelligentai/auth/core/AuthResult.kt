package com.shahzad.intelligentai.auth.core

/** Session metadata only. Secret tokens stay inside the future repository implementation. */
data class AuthSessionSnapshot(
    val subjectId: String,
    val displayName: String,
    val role: AuthRole,
    val expiresAtEpochSeconds: Long?
)

enum class AuthRole { USER, ADMIN }

sealed interface AuthResult {
    data class Success(val session: AuthSessionSnapshot) : AuthResult
    data class Pending(
        val challengeReference: String,
        val expiresAtEpochSeconds: Long?
    ) : AuthResult
    data class Failure(
        val error: AuthError,
        val retryAfterMillis: Long? = null
    ) : AuthResult
}

enum class VipIdReservationStatus {
    UNCHECKED,
    AVAILABLE,
    RESERVED,
    UNAVAILABLE
}

data class VipIdReservationResult(
    val vipId: String,
    val status: VipIdReservationStatus,
    val reservationExpiresAtEpochSeconds: Long? = null
)
