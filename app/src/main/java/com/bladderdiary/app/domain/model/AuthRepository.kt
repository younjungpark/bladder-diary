package com.bladderdiary.app.domain.model

import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val sessionFlow: Flow<UserSession?>
    val rememberedAccountFlow: Flow<AuthAccount?>
    val accountSwitchArmedFlow: Flow<Boolean>

    suspend fun signUp(email: String, password: String): Result<SignUpResult>
    suspend fun signIn(email: String, password: String): Result<AuthResult>
    suspend fun resendSignupConfirmation(email: String): Result<Unit> =
        Result.failure(IllegalStateException("이메일 확인 재전송을 지원하지 않습니다."))
    suspend fun requestPasswordReset(email: String): Result<Unit> =
        Result.failure(IllegalStateException("비밀번호 찾기를 지원하지 않습니다."))
    suspend fun updatePassword(newPassword: String): Result<AuthResult> =
        Result.failure(IllegalStateException("비밀번호 재설정을 지원하지 않습니다."))
    suspend fun signInWithSocial(provider: SocialProvider): Result<Unit>
    suspend fun handleAuthCallback(callbackUrl: String): Result<AuthCallbackResult> =
        handleOAuthCallback(callbackUrl).map { result ->
            AuthCallbackResult(type = AuthCallbackType.OAUTH, userId = result.userId)
        }
    suspend fun handleOAuthCallback(callbackUrl: String): Result<AuthResult> =
        Result.failure(IllegalStateException("인증 콜백을 지원하지 않습니다."))
    suspend fun armAccountSwitch()
    suspend fun clearPendingAccountSwitch()
    suspend fun signOut()
    suspend fun deleteAccountData(): Result<Unit> =
        Result.failure(IllegalStateException("회원탈퇴를 지원하지 않습니다."))
    suspend fun getSession(): UserSession?
    suspend fun refreshSession(staleAccessToken: String? = null): Result<UserSession>
}
