package com.shahzad.intelligentai.auth.core

/**
 * Contract only; Phase 1 intentionally provides no implementation.
 * Existing AccountSecurity.kt and HubApi.kt are not modified by this contract.
 */
interface AuthRepository {
    suspend fun signIn(request: UserSignInRequest): AuthResult
    suspend fun createAccount(request: UserSignUpRequest): AuthResult
    suspend fun reserveVipId(request: VipIdReservationRequest): VipIdReservationResult
    suspend fun startAccountRecovery(request: AccountRecoveryRequest): AuthResult
    suspend fun beginAdminAuthentication(request: AdminAuthenticationRequest): AuthResult
    suspend fun verifyAdminOtp(request: AdminOtpVerificationRequest): AuthResult
}

data class UserSignInRequest(val identity: String, val password: CharArray)
data class UserSignUpRequest(
    val phoneNumber: String,
    val displayName: String,
    val requestedVipId: String
)
data class VipIdReservationRequest(val requestedVipId: String)
data class AccountRecoveryRequest(val identity: String)
data class AdminAuthenticationRequest(val providerHint: String? = null)
data class AdminOtpVerificationRequest(
    val challengeReference: String,
    val oneTimeCode: CharArray
)
