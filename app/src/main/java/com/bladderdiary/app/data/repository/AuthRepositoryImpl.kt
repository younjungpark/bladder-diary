package com.bladderdiary.app.data.repository

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.bladderdiary.app.data.backup.BackupDekStore
import com.bladderdiary.app.data.backup.BackupPreferenceStore
import com.bladderdiary.app.data.local.AppDatabase
import com.bladderdiary.app.data.local.CloudSyncPreferenceStore
import com.bladderdiary.app.data.local.RecordEditorPreferenceDataSource
import com.bladderdiary.app.data.remote.PendingOAuthAttempt
import com.bladderdiary.app.data.remote.PinStoreDataSource
import com.bladderdiary.app.data.remote.SessionStore
import com.bladderdiary.app.data.remote.SupabaseApi
import com.bladderdiary.app.data.remote.SupabaseAuthClient
import com.bladderdiary.app.data.remote.SupabaseAuthException
import com.bladderdiary.app.data.remote.dto.AccountDeletionRequestDto
import com.bladderdiary.app.data.remote.parseAuthCallbackEnvelope
import com.bladderdiary.app.data.remote.resolveProvider
import com.bladderdiary.app.data.remote.safeTypeName
import com.bladderdiary.app.data.security.E2eeLocalKeyStoreDataSource
import com.bladderdiary.app.domain.model.AuthCallbackResult
import com.bladderdiary.app.domain.model.AuthCallbackType
import com.bladderdiary.app.domain.model.AuthRepository
import com.bladderdiary.app.domain.model.AuthResult
import com.bladderdiary.app.domain.model.SignUpResult
import com.bladderdiary.app.domain.model.SocialProvider
import com.bladderdiary.app.domain.model.UserSession
import com.bladderdiary.app.domain.model.toAuthAccount
import com.bladderdiary.app.worker.BackupWorkScheduler
import com.bladderdiary.app.worker.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class AuthRepositoryImpl(
    private val appContext: Context,
    private val api: SupabaseApi,
    private val authClient: SupabaseAuthClient,
    private val sessionStore: SessionStore,
    private val db: AppDatabase,
    private val pinStore: PinStoreDataSource,
    private val localKeyStore: E2eeLocalKeyStoreDataSource,
    private val syncScheduler: SyncScheduler,
    private val cloudSyncPreferenceStore: CloudSyncPreferenceStore,
    private val recordEditorPreferenceStore: RecordEditorPreferenceDataSource,
    private val backupScheduler: BackupWorkScheduler,
    private val backupDekStore: BackupDekStore,
    private val backupPreferenceStore: BackupPreferenceStore,
    private val diagnosticLog: (String) -> Unit = {}
) : AuthRepository {
    override val sessionFlow: Flow<UserSession?> = sessionStore.sessionFlow
    private val refreshMutex = Mutex()
    private val oauthAttemptMutex = Mutex()
    private val sessionMutationMutex = Mutex()
    private var pendingRecoverySession: UserSession? = null

    override suspend fun signUp(email: String, password: String): Result<SignUpResult> =
        runCatching {
            val response = api.signUp(email, password, authClient.redirectUri)
            if (response.accessToken != null) {
                val session = response.toSession(
                    fallbackEmail = email.trim(),
                    fallbackProvider = "email"
                )
                val persistedSession = persistApprovedSession(session)
                SignUpResult(
                    userId = persistedSession.userId,
                    isEmailConfirmationRequired = false
                )
            } else {
                SignUpResult(
                    userId = response.user?.id,
                    isEmailConfirmationRequired = true
                )
            }
        }

    override suspend fun signIn(email: String, password: String): Result<AuthResult> = runCatching {
        val response = api.signIn(email, password)
        val session = response.toSession(
            fallbackEmail = email.trim(),
            fallbackProvider = "email"
        )
        val persistedSession = persistApprovedSession(session)
        AuthResult(userId = persistedSession.userId)
    }

    override suspend fun resendSignupConfirmation(email: String): Result<Unit> = runCatching {
        api.resendSignupConfirmation(email.trim(), authClient.redirectUri)
    }

    override suspend fun requestPasswordReset(email: String): Result<Unit> = runCatching {
        api.requestPasswordReset(email.trim(), authClient.redirectUri)
    }

    override suspend fun updatePassword(newPassword: String): Result<AuthResult> = runCatching {
        val recoverySession = pendingRecoverySession
            ?: throw IllegalStateException("비밀번호 재설정 링크가 만료되었거나 유효하지 않습니다.")
        val user = api.updatePassword(recoverySession.accessToken, newPassword)
        val updatedSession = recoverySession.copy(
            email = user.email ?: recoverySession.email,
            provider = resolveProvider(
                preferredProvider = user.appMetadata?.provider,
                fallbackProvider = "email"
            )
        )
        val persistedSession = persistApprovedSession(updatedSession)
        pendingRecoverySession = null
        AuthResult(userId = persistedSession.userId)
    }

    override suspend fun signInWithSocial(
        provider: SocialProvider,
        attemptId: String
    ): Result<Unit> = oauthAttemptMutex.withLock {
        runCatching {
            sessionStore.savePendingOAuthAttempt(provider.providerKey, attemptId)
            val authUri = Uri.parse(authClient.buildOAuthSignInUrl(provider, attemptId))
            val customTabsIntent = CustomTabsIntent.Builder().build()
            customTabsIntent.intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            if (isChromeAvailable()) {
                customTabsIntent.intent.setPackage(CHROME_PACKAGE)
            }
            customTabsIntent.launchUrl(appContext, authUri)
        }.onFailure {
            sessionStore.clearPendingOAuthAttempt(attemptId)
        }
    }

    override suspend fun cancelPendingSocialSignIn(attemptId: String?): Result<Unit> =
        oauthAttemptMutex.withLock {
            runCatching {
                sessionStore.clearPendingOAuthAttempt(attemptId)
            }
        }

    override suspend fun handleAuthCallback(callbackUrl: String): Result<AuthCallbackResult> =
        oauthAttemptMutex.withLock {
            runCatching {
                val envelope = parseAuthCallbackEnvelope(callbackUrl)
                if (envelope.type == AuthCallbackType.OAUTH) {
                    val pendingAttempt = sessionStore.getPendingOAuthAttempt()
                    val hasActiveSession = getSession() != null
                    val validationFailure = runCatching {
                        validateOAuthCallbackAttempt(
                            pendingAttempt = pendingAttempt,
                            callbackAttemptId = envelope.oauthAttemptId,
                            hasActiveSession = hasActiveSession
                        )
                    }.exceptionOrNull()
                    if (validationFailure != null) {
                        return@runCatching AuthCallbackResult(
                            type = AuthCallbackType.OAUTH,
                            isIgnored = true
                        )
                    }

                    checkNotNull(pendingAttempt)
                    try {
                        processAuthCallback(
                            callbackUrl = callbackUrl,
                            fallbackProvider = pendingAttempt.provider
                        )
                    } finally {
                        sessionStore.clearPendingOAuthAttempt(pendingAttempt.attemptId)
                    }
                } else {
                    processAuthCallback(
                        callbackUrl = callbackUrl,
                        fallbackProvider = null
                    )
                }
            }
        }

    override suspend fun signOut() {
        pendingRecoverySession = null
        sessionStore.clear()
    }

    override suspend fun deleteAccountData(): Result<Unit> {
        val session = getSession() ?: return Result.failure(
            IllegalStateException("로그인이 필요합니다.")
        )

        return runCatching {
            withFreshAccessToken(session) { token ->
                api.createAccountDeletionRequest(
                    accessToken = token,
                    request = session.toAccountDeletionRequest()
                )
                api.deleteAccountData(token, session.userId)
            }
            syncScheduler.cancel()
            backupScheduler.cancel()
            withContext(Dispatchers.IO) {
                db.clearAllTables()
                pinStore.clearUser(session.userId)
                localKeyStore.clearDek(session.userId)
                cloudSyncPreferenceStore.clearUser(session.userId)
                recordEditorPreferenceStore.clearUser(session.userId)
                backupDekStore.clear(session.userId)
                backupPreferenceStore.clearUser(session.userId)
                sessionStore.clearAll()
            }
        }
    }

    override suspend fun getSession(): UserSession? = sessionFlow.first()

    override suspend fun refreshSession(staleAccessToken: String?): Result<UserSession> =
        refreshMutex.withLock {
            val current = getSession()
                ?: return@withLock Result.failure(IllegalStateException("로그인이 필요합니다."))
            if (staleAccessToken != null && current.accessToken != staleAccessToken) {
                diagnosticLog("refresh skipped because a newer session is already stored")
                return@withLock Result.success(current)
            }
            if (current.refreshToken.isBlank()) {
                return@withLock Result.failure(
                    IllegalStateException("리프레시 토큰이 없습니다. 다시 로그인해주세요.")
                )
            }

            diagnosticLog("refresh start")
            runCatching {
                val response = api.refreshSession(current.refreshToken)
                val refreshed = response.toSession(
                    fallbackUserId = current.userId,
                    fallbackRefreshToken = current.refreshToken,
                    fallbackEmail = current.email,
                    fallbackProvider = current.provider
                )
                persistApprovedSession(refreshed)
            }.also { result ->
                if (result.isSuccess) {
                    diagnosticLog("refresh success")
                } else {
                    val error = result.exceptionOrNull()
                    diagnosticLog("refresh failed error=${error?.safeTypeName() ?: "UnknownError"}")
                }
            }
        }

    private suspend fun persistApprovedSession(session: UserSession): UserSession =
        sessionMutationMutex.withLock {
            sessionStore.save(session)
            session
        }

    private suspend fun persistCallbackSession(session: UserSession): UserSession =
        sessionMutationMutex.withLock {
            ensureNoActiveSession()
            sessionStore.save(session)
            session
        }

    private suspend fun processAuthCallback(
        callbackUrl: String,
        fallbackProvider: String?
    ): AuthCallbackResult {
        val callback = authClient.createSessionFromCallback(
            callbackUrl = callbackUrl,
            fallbackProvider = fallbackProvider
        )
        return if (callback.type == AuthCallbackType.PASSWORD_RECOVERY) {
            ensureNoActiveSession()
            pendingRecoverySession = callback.session
            AuthCallbackResult(type = callback.type)
        } else {
            val persistedSession = persistCallbackSession(callback.session)
            AuthCallbackResult(
                type = callback.type,
                userId = persistedSession.userId
            )
        }
    }

    private suspend fun ensureNoActiveSession() {
        if (getSession() != null) {
            throw SupabaseAuthException(409, "active_session_exists")
        }
    }

    private suspend fun <T> withFreshAccessToken(
        session: UserSession,
        block: suspend (String) -> T
    ): T = try {
        block(session.accessToken)
    } catch (error: Throwable) {
        if (!error.isJwtExpiredForAuth()) {
            throw error
        }
        val refreshed = refreshSession(session.accessToken).getOrThrow()
        block(refreshed.accessToken)
    }

    private fun isChromeAvailable(): Boolean {
        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com")
        )
        intent.`package` = CHROME_PACKAGE
        return intent.resolveActivity(appContext.packageManager) != null
    }

    companion object {
        private const val CHROME_PACKAGE = "com.android.chrome"
    }
}

internal fun validateOAuthCallbackAttempt(
    pendingAttempt: PendingOAuthAttempt?,
    callbackAttemptId: String?,
    hasActiveSession: Boolean
) {
    if (hasActiveSession) {
        throw SupabaseAuthException(409, "active_session_exists")
    }
    val expectedAttemptId = pendingAttempt?.attemptId
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: throw SupabaseAuthException(409, "oauth_attempt_not_active")
    val actualAttemptId = callbackAttemptId?.trim()?.takeIf { it.isNotEmpty() }
    if (actualAttemptId != expectedAttemptId) {
        throw SupabaseAuthException(409, "oauth_attempt_mismatch")
    }
}

private fun Throwable.isJwtExpiredForAuth(): Boolean {
    val text = message?.lowercase() ?: return false
    return text.contains("jwt expired") || text.contains("pgrst303")
}

private fun UserSession.toAccountDeletionRequest(): AccountDeletionRequestDto {
    val account = toAuthAccount()
    return AccountDeletionRequestDto(
        userId = userId,
        email = email?.trim()?.takeIf { it.isNotEmpty() },
        provider = provider?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
        accountSummary = account.summary
    )
}

private fun com.bladderdiary.app.data.remote.dto.AuthResponseDto.toSession(
    fallbackUserId: String? = null,
    fallbackRefreshToken: String? = null,
    fallbackEmail: String? = null,
    fallbackProvider: String? = null
): UserSession {
    val userId = user?.id ?: fallbackUserId ?: throw IllegalStateException("사용자 정보가 없습니다.")
    val accessToken = accessToken ?: throw IllegalStateException("액세스 토큰이 없습니다.")
    val refreshToken = refreshToken ?: fallbackRefreshToken ?: ""
    return UserSession(
        userId = userId,
        accessToken = accessToken,
        refreshToken = refreshToken,
        email = user?.email ?: fallbackEmail,
        provider = resolveProvider(
            preferredProvider = user?.appMetadata?.provider,
            fallbackProvider = fallbackProvider
        )
    )
}
