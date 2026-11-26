package com.bladderdiary.app.presentation.auth

import com.bladderdiary.app.MainDispatcherRule
import com.bladderdiary.app.data.remote.SupabaseAuthException
import com.bladderdiary.app.domain.model.AuthCallbackResult
import com.bladderdiary.app.domain.model.AuthCallbackType
import com.bladderdiary.app.domain.model.AuthRepository
import com.bladderdiary.app.domain.model.AuthResult
import com.bladderdiary.app.domain.model.CloudSyncPreference
import com.bladderdiary.app.domain.model.SignUpResult
import com.bladderdiary.app.domain.model.SocialProvider
import com.bladderdiary.app.domain.model.SyncReport
import com.bladderdiary.app.domain.model.UserSession
import com.bladderdiary.app.domain.model.VoidingEvent
import com.bladderdiary.app.domain.model.VoidingRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `앱 시작 시 로그인 세션이 있으면 원격 복원을 시도한다`() = runTest {
        val authRepository = FakeAuthRepository(
            initialSession = null
        )
        val voidingRepository = FakeVoidingRepository(
            initialCloudSyncPreference = CloudSyncPreference(
                isEnabled = true,
                hasUserChoice = true
            )
        )

        AuthViewModel(
            authRepository = authRepository,
            voidingRepository = voidingRepository
        )
        authRepository.emitSession(
            UserSession(
                userId = "user-1",
                accessToken = "access",
                refreshToken = "refresh"
            )
        )
        advanceUntilIdle()

        assertEquals(1, voidingRepository.fetchAndSyncAllCallCount)
    }

    @Test
    fun `클라우드 동기화가 꺼져 있으면 로그인 세션이 있어도 원격 복원을 건너뛴다`() = runTest {
        val authRepository = FakeAuthRepository(
            initialSession = null
        )
        val voidingRepository = FakeVoidingRepository(
            initialCloudSyncPreference = CloudSyncPreference(
                isEnabled = false,
                hasUserChoice = true
            )
        )

        AuthViewModel(
            authRepository = authRepository,
            voidingRepository = voidingRepository
        )
        authRepository.emitSession(
            UserSession(
                userId = "user-1",
                accessToken = "access",
                refreshToken = "refresh"
            )
        )
        advanceUntilIdle()

        assertEquals(0, voidingRepository.fetchAndSyncAllCallCount)
    }

    @Test
    fun `클라우드 동기화를 다시 켜면 원격 복원을 다시 시도한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val voidingRepository = FakeVoidingRepository(
            initialCloudSyncPreference = CloudSyncPreference(
                isEnabled = true,
                hasUserChoice = true
            )
        )

        AuthViewModel(
            authRepository = authRepository,
            voidingRepository = voidingRepository
        )
        authRepository.emitSession(
            UserSession(
                userId = "user-1",
                accessToken = "access",
                refreshToken = "refresh"
            )
        )
        advanceUntilIdle()
        voidingRepository.emitCloudSyncPreference(isEnabled = false)
        advanceUntilIdle()
        voidingRepository.emitCloudSyncPreference(isEnabled = true)
        advanceUntilIdle()

        assertEquals(2, voidingRepository.fetchAndSyncAllCallCount)
    }

    @Test
    fun `로그아웃 상태에서 원하는 소셜 로그인을 바로 시작한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(
            authRepository = authRepository,
            voidingRepository = FakeVoidingRepository()
        )

        advanceUntilIdle()
        viewModel.signInWithSocial(SocialProvider.GOOGLE)
        advanceUntilIdle()

        assertEquals(1, authRepository.signInWithSocialCallCount)
        assertTrue(viewModel.uiState.value.isOAuthLoading)
    }

    @Test
    fun `Google 인증을 취소하면 로딩을 해제하고 즉시 다시 시도한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.signInWithSocial(SocialProvider.GOOGLE)
        advanceUntilIdle()
        viewModel.handleOAuthBrowserClosed()
        viewModel.signInWithSocial(SocialProvider.GOOGLE)
        advanceUntilIdle()

        assertEquals(1, authRepository.cancelPendingSocialSignInCallCount)
        assertEquals(2, authRepository.signInWithSocialCallCount)
        assertEquals(
            authRepository.socialAttempts.first().second,
            authRepository.cancelledAttemptIds.single()
        )
        assertTrue(
            authRepository.socialAttempts.first().second !=
                authRepository.socialAttempts.last().second
        )
        assertTrue(viewModel.uiState.value.isOAuthLoading)
        assertEquals(SocialProvider.GOOGLE, viewModel.uiState.value.pendingProvider)
    }

    @Test
    fun `Kakao 인증을 취소하면 로딩을 해제하고 즉시 다시 시도한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.signInWithSocial(SocialProvider.KAKAO)
        advanceUntilIdle()
        viewModel.handleOAuthBrowserClosed()
        viewModel.signInWithSocial(SocialProvider.KAKAO)
        advanceUntilIdle()

        assertEquals(1, authRepository.cancelPendingSocialSignInCallCount)
        assertEquals(2, authRepository.signInWithSocialCallCount)
        assertEquals(SocialProvider.KAKAO, viewModel.uiState.value.pendingProvider)
        assertTrue(viewModel.uiState.value.isOAuthLoading)
    }

    @Test
    fun `Kakao 인증을 취소하면 이메일 로그인을 선택할 수 있다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.signInWithSocial(SocialProvider.KAKAO)
        advanceUntilIdle()
        viewModel.handleOAuthBrowserClosed()
        advanceUntilIdle()
        viewModel.onEmailChange("user@example.com")
        viewModel.onPasswordChange("password")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepository.cancelPendingSocialSignInCallCount)
        assertEquals(1, authRepository.signInCallCount)
        assertTrue(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `정상 OAuth callback은 취소로 처리하지 않고 세션을 유지한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.signInWithSocial(SocialProvider.GOOGLE)
        advanceUntilIdle()
        viewModel.handleAuthCallback("bladderdiary://auth/callback")
        advanceUntilIdle()

        assertEquals(1, authRepository.handleAuthCallbackCallCount)
        assertEquals(0, authRepository.cancelPendingSocialSignInCallCount)
        assertTrue(viewModel.uiState.value.isLoggedIn)
        assertTrue(!viewModel.uiState.value.isOAuthLoading)
    }

    @Test
    fun `정상 Kakao callback도 취소로 처리하지 않고 세션을 유지한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.signInWithSocial(SocialProvider.KAKAO)
        advanceUntilIdle()
        viewModel.handleAuthCallback("bladderdiary://auth/callback")
        advanceUntilIdle()

        assertEquals(1, authRepository.handleAuthCallbackCallCount)
        assertTrue(viewModel.uiState.value.isLoggedIn)
        assertTrue(!viewModel.uiState.value.isOAuthLoading)
    }

    @Test
    fun `이전 시도의 늦은 callback은 현재 재시도 상태를 변경하지 않는다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.signInWithSocial(SocialProvider.GOOGLE)
        advanceUntilIdle()
        viewModel.handleOAuthBrowserClosed()
        viewModel.signInWithSocial(SocialProvider.GOOGLE)
        advanceUntilIdle()
        authRepository.authCallbackResult = Result.success(
            AuthCallbackResult(type = AuthCallbackType.OAUTH, isIgnored = true)
        )

        viewModel.handleAuthCallback("bladderdiary://auth/callback")
        advanceUntilIdle()

        assertTrue(!viewModel.uiState.value.isOAuthLoading)
        assertEquals(null, viewModel.uiState.value.pendingProvider)
        assertTrue(!viewModel.uiState.value.isLoggedIn)
        assertEquals(2, authRepository.cancelPendingSocialSignInCallCount)
        assertEquals(
            authRepository.socialAttempts.last().second,
            authRepository.cancelledAttemptIds.last()
        )
        assertEquals(
            "이전 로그인 응답을 무시했습니다. 다시 시도해주세요.",
            viewModel.uiState.value.infoMessage
        )
    }

    @Test
    fun `늦은 callback 처리 중 도착한 현재 callback도 이어서 처리한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        authRepository.queuedAuthCallbackResults += Result.success(
            AuthCallbackResult(type = AuthCallbackType.OAUTH, isIgnored = true)
        )
        authRepository.queuedAuthCallbackResults += Result.success(
            AuthCallbackResult(type = AuthCallbackType.OAUTH, userId = "user-1")
        )
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.signInWithSocial(SocialProvider.GOOGLE)
        advanceUntilIdle()
        viewModel.handleAuthCallback("bladderdiary://auth/callback?oauth_attempt_id=old")
        viewModel.handleAuthCallback("bladderdiary://auth/callback?oauth_attempt_id=current")
        advanceUntilIdle()

        assertEquals(2, authRepository.handleAuthCallbackCallCount)
        assertTrue(viewModel.uiState.value.isLoggedIn)
        assertTrue(!viewModel.uiState.value.isOAuthLoading)
        assertTrue(!viewModel.uiState.value.isCallbackLoading)
    }

    @Test
    fun `OAuth 실패 callback은 취소 안내와 구분한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        authRepository.authCallbackResult = Result.failure(
            SupabaseAuthException(400, "access_denied")
        )
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.signInWithSocial(SocialProvider.KAKAO)
        advanceUntilIdle()
        viewModel.handleAuthCallback("bladderdiary://auth/callback")
        advanceUntilIdle()

        assertTrue(!viewModel.uiState.value.isOAuthLoading)
        assertEquals(null, viewModel.uiState.value.infoMessage)
        assertEquals(
            "소셜 로그인 처리에 실패했습니다. 다시 시도해주세요.",
            viewModel.uiState.value.oauthErrorMessage
        )
    }

    @Test
    fun `활성 OAuth 시도가 없어도 저장소의 pending 시도를 정리한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.handleOAuthBrowserClosed()
        advanceUntilIdle()

        assertEquals(1, authRepository.cancelPendingSocialSignInCallCount)
        assertEquals(listOf<String?>(null), authRepository.cancelledAttemptIds)
        assertEquals(AuthUiState(), viewModel.uiState.value)
    }

    @Test
    fun `회원탈퇴 성공 시 저장소를 호출하고 로그아웃 상태가 된다`() = runTest {
        val authRepository = FakeAuthRepository(
            initialSession = UserSession(
                userId = "user-1",
                accessToken = "access",
                refreshToken = "refresh"
            )
        )
        val viewModel = AuthViewModel(
            authRepository = authRepository,
            voidingRepository = FakeVoidingRepository()
        )

        advanceUntilIdle()
        viewModel.deleteAccountData()
        advanceUntilIdle()

        assertEquals(1, authRepository.deleteAccountDataCallCount)
        assertTrue(!viewModel.uiState.value.isLoggedIn)
        assertTrue(!viewModel.uiState.value.isDeletingAccount)
    }

    @Test
    fun `회원탈퇴 실패 시 오류 메시지를 노출하고 로그인 상태를 유지한다`() = runTest {
        val authRepository = FakeAuthRepository(
            initialSession = UserSession(
                userId = "user-1",
                accessToken = "access",
                refreshToken = "refresh"
            )
        )
        authRepository.deleteAccountDataResult = Result.failure(
            IllegalStateException("클라우드 기록 삭제 실패")
        )
        val viewModel = AuthViewModel(
            authRepository = authRepository,
            voidingRepository = FakeVoidingRepository()
        )

        advanceUntilIdle()
        viewModel.deleteAccountData()
        advanceUntilIdle()

        assertEquals(1, authRepository.deleteAccountDataCallCount)
        assertTrue(viewModel.uiState.value.isLoggedIn)
        assertEquals(
            "클라우드 기록 삭제 실패",
            viewModel.uiState.value.accountDeletionErrorMessage
        )
    }

    @Test
    fun `잘못된 이메일과 빈 비밀번호는 저장소 호출 전에 검증한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.onEmailChange("invalid")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(0, authRepository.signInCallCount)
        assertEquals("올바른 이메일 형식으로 입력해주세요.", viewModel.uiState.value.emailError)
        assertEquals("비밀번호를 입력해주세요.", viewModel.uiState.value.passwordError)
    }

    @Test
    fun `이메일 로그인은 공백을 제거하고 중복 요청을 막는다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        authRepository.signInGate = CompletableDeferred()
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.onEmailChange("  user@example.com  ")
        viewModel.onPasswordChange("password")
        viewModel.submit()
        viewModel.submit()
        assertEquals(1, authRepository.signInCallCount)
        authRepository.signInGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, authRepository.signInCallCount)
        assertEquals("user@example.com", authRepository.lastSignInEmail)
        assertTrue(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `이메일 로그인 실패는 원시 오류 대신 사용자 메시지를 표시한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        authRepository.signInResult = Result.failure(
            SupabaseAuthException(400, "invalid_credentials")
        )
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.onEmailChange("user@example.com")
        viewModel.onPasswordChange("password")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals("이메일 또는 비밀번호를 확인해주세요.", viewModel.uiState.value.errorMessage)
    }

    @Test
    fun `이메일 회원가입 성공 후 확인 대기 상태로 이동한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        authRepository.signUpResult = Result.success(SignUpResult("user-1", true))
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.showSignUp()
        viewModel.onEmailChange("user@example.com")
        viewModel.onPasswordChange("password")
        viewModel.onPasswordConfirmationChange("password")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(AuthScreenMode.EMAIL_CONFIRMATION, viewModel.uiState.value.screenMode)
        assertEquals("", viewModel.uiState.value.password)
    }

    @Test
    fun `비밀번호 확인 불일치 시 회원가입 요청을 보내지 않는다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.showSignUp()
        viewModel.onEmailChange("user@example.com")
        viewModel.onPasswordChange("password")
        viewModel.onPasswordConfirmationChange("different")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(0, authRepository.signUpCallCount)
        assertEquals(
            "비밀번호가 서로 일치하지 않습니다.",
            viewModel.uiState.value.passwordConfirmationError
        )
    }

    @Test
    fun `확인 대기 상태에서 인증 메일을 다시 요청한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        authRepository.signUpResult = Result.success(SignUpResult("user-1", true))
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())
        viewModel.showSignUp()
        viewModel.onEmailChange("user@example.com")
        viewModel.onPasswordChange("password")
        viewModel.onPasswordConfirmationChange("password")
        viewModel.submit()
        advanceUntilIdle()

        authRepository.resendGate = CompletableDeferred()
        viewModel.resendSignupConfirmation()
        viewModel.resendSignupConfirmation()
        assertEquals(1, authRepository.resendSignupConfirmationCallCount)
        authRepository.resendGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, authRepository.resendSignupConfirmationCallCount)
        assertTrue(viewModel.uiState.value.infoMessage?.contains("다시 요청") == true)
    }

    @Test
    fun `비밀번호 찾기는 계정 존재 여부를 노출하지 않는 완료 메시지를 표시한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.showForgotPassword()
        viewModel.onEmailChange("user@example.com")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepository.requestPasswordResetCallCount)
        assertTrue(viewModel.uiState.value.infoMessage?.startsWith("가입된 계정이라면") == true)
    }

    @Test
    fun `연이어 도착한 callback을 버리지 않고 순서대로 처리한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        authRepository.authCallbackResult = Result.success(
            AuthCallbackResult(AuthCallbackType.PASSWORD_RECOVERY)
        )
        authRepository.callbackGate = CompletableDeferred()
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())

        viewModel.handleAuthCallback("bladderdiary://auth/callback")
        viewModel.handleAuthCallback("bladderdiary://auth/callback")
        assertEquals(1, authRepository.handleAuthCallbackCallCount)
        authRepository.callbackGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, authRepository.handleAuthCallbackCallCount)
        assertEquals(AuthScreenMode.RESET_PASSWORD, viewModel.uiState.value.screenMode)
        assertTrue(!viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `로그아웃 상태에서 이메일 로그인을 바로 진행한다`() = runTest {
        val authRepository = FakeAuthRepository(initialSession = null)
        val viewModel = AuthViewModel(authRepository, FakeVoidingRepository())
        advanceUntilIdle()

        viewModel.onEmailChange("user@example.com")
        viewModel.onPasswordChange("password")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(1, authRepository.signInCallCount)
        assertTrue(viewModel.uiState.value.errorMessage == null)
    }
}

private class FakeAuthRepository(initialSession: UserSession?) : AuthRepository {
    private val sessionState = MutableStateFlow(initialSession)
    var signInWithSocialCallCount: Int = 0
    var signInCallCount: Int = 0
    var signUpCallCount: Int = 0
    var resendSignupConfirmationCallCount: Int = 0
    var requestPasswordResetCallCount: Int = 0
    var updatePasswordCallCount: Int = 0
    var handleAuthCallbackCallCount: Int = 0
    var cancelPendingSocialSignInCallCount: Int = 0
    val socialAttempts = mutableListOf<Pair<SocialProvider, String>>()
    val cancelledAttemptIds = mutableListOf<String?>()
    var lastSignInEmail: String? = null
    var signInGate: CompletableDeferred<Unit>? = null
    var resendGate: CompletableDeferred<Unit>? = null
    var callbackGate: CompletableDeferred<Unit>? = null
    var deleteAccountDataCallCount: Int = 0
    var deleteAccountDataResult: Result<Unit> = Result.success(Unit)
    var signInResult: Result<AuthResult> = Result.success(AuthResult("user-1"))
    var signUpResult: Result<SignUpResult> = Result.success(SignUpResult("user-1", false))
    var resendSignupConfirmationResult: Result<Unit> = Result.success(Unit)
    var requestPasswordResetResult: Result<Unit> = Result.success(Unit)
    var updatePasswordResult: Result<AuthResult> = Result.success(AuthResult("user-1"))
    var authCallbackResult: Result<AuthCallbackResult> = Result.success(
        AuthCallbackResult(AuthCallbackType.OAUTH, "user-1")
    )
    val queuedAuthCallbackResults = mutableListOf<Result<AuthCallbackResult>>()

    override val sessionFlow: Flow<UserSession?> = sessionState

    override suspend fun signUp(email: String, password: String): Result<SignUpResult> {
        signUpCallCount += 1
        return signUpResult
    }

    override suspend fun signIn(email: String, password: String): Result<AuthResult> {
        signInCallCount += 1
        lastSignInEmail = email
        signInGate?.await()
        if (signInResult.isSuccess) {
            sessionState.value = UserSession("user-1", "access", "refresh", provider = "email")
        }
        return signInResult
    }

    override suspend fun resendSignupConfirmation(email: String): Result<Unit> {
        resendSignupConfirmationCallCount += 1
        resendGate?.await()
        return resendSignupConfirmationResult
    }

    override suspend fun requestPasswordReset(email: String): Result<Unit> {
        requestPasswordResetCallCount += 1
        return requestPasswordResetResult
    }

    override suspend fun updatePassword(newPassword: String): Result<AuthResult> {
        updatePasswordCallCount += 1
        if (updatePasswordResult.isSuccess) {
            sessionState.value = UserSession("user-1", "access", "refresh", provider = "email")
        }
        return updatePasswordResult
    }

    override suspend fun signInWithSocial(
        provider: SocialProvider,
        attemptId: String
    ): Result<Unit> {
        signInWithSocialCallCount += 1
        socialAttempts += provider to attemptId
        return Result.success(Unit)
    }

    override suspend fun cancelPendingSocialSignIn(attemptId: String?): Result<Unit> {
        cancelPendingSocialSignInCallCount += 1
        cancelledAttemptIds += attemptId
        return Result.success(Unit)
    }

    override suspend fun handleOAuthCallback(callbackUrl: String): Result<AuthResult> {
        sessionState.value = UserSession("user-1", "access", "refresh")
        return Result.success(AuthResult("user-1"))
    }

    override suspend fun handleAuthCallback(callbackUrl: String): Result<AuthCallbackResult> {
        handleAuthCallbackCallCount += 1
        callbackGate?.await()
        val result = if (queuedAuthCallbackResults.isEmpty()) {
            authCallbackResult
        } else {
            queuedAuthCallbackResults.removeAt(0)
        }
        if (result.getOrNull()?.type != AuthCallbackType.PASSWORD_RECOVERY &&
            result.getOrNull()?.isIgnored != true &&
            result.isSuccess
        ) {
            sessionState.value = UserSession("user-1", "access", "refresh")
        }
        return result
    }

    override suspend fun signOut() {
        sessionState.value = null
    }

    override suspend fun deleteAccountData(): Result<Unit> {
        deleteAccountDataCallCount += 1
        if (deleteAccountDataResult.isSuccess) {
            sessionState.value = null
        }
        return deleteAccountDataResult
    }

    override suspend fun getSession(): UserSession? = sessionState.value

    override suspend fun refreshSession(staleAccessToken: String?): Result<UserSession> =
        Result.success(sessionState.value ?: UserSession("user-1", "access", "refresh"))

    fun emitSession(session: UserSession?) {
        sessionState.value = session
    }
}

private class FakeVoidingRepository(
    initialCloudSyncPreference: CloudSyncPreference = CloudSyncPreference(
        isEnabled = false,
        hasUserChoice = true
    )
) : VoidingRepository {
    var fetchAndSyncAllCallCount: Int = 0
    private val cloudSyncPreference = MutableStateFlow(initialCloudSyncPreference)

    override suspend fun addNow(
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun addAt(
        date: LocalDate,
        hour: Int,
        minute: Int,
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun updateEvent(
        localId: String,
        hour: Int,
        minute: Int,
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun getByDateRange(
        startDate: LocalDate,
        endDate: LocalDate
    ): Result<List<VoidingEvent>> = Result.success(emptyList())

    override fun observeByDate(date: LocalDate): Flow<List<VoidingEvent>> =
        MutableStateFlow(emptyList())

    override fun observeDailyCount(date: LocalDate): Flow<Int> = MutableStateFlow(0)

    override fun observeMonthlyCounts(yearMonth: String): Flow<Map<LocalDate, Int>> =
        MutableStateFlow(emptyMap())

    override fun observePendingSyncCount(): Flow<Int> = MutableStateFlow(0)

    override fun observePendingSyncError(): Flow<String?> = MutableStateFlow(null)

    override fun observeSyncInProgress(): Flow<Boolean> = MutableStateFlow(false)

    override fun observeCloudSyncPreference(): Flow<CloudSyncPreference> = cloudSyncPreference

    override fun observeDefaultUrgency(): Flow<Int> = MutableStateFlow(3)

    override suspend fun delete(localId: String): Result<Unit> = Result.success(Unit)

    override suspend fun fetchAndSyncAll(): Result<Unit> {
        fetchAndSyncAllCallCount += 1
        return Result.success(Unit)
    }

    override suspend fun syncPending(): Result<SyncReport> = Result.success(SyncReport(0, 0))

    override suspend fun requeueAllForUpload(): Result<Unit> = Result.success(Unit)

    override suspend fun setCloudSyncEnabled(isEnabled: Boolean): Result<Unit> {
        cloudSyncPreference.value = CloudSyncPreference(
            isEnabled = isEnabled,
            hasUserChoice = true
        )
        return Result.success(Unit)
    }

    fun emitCloudSyncPreference(isEnabled: Boolean) {
        cloudSyncPreference.value = CloudSyncPreference(
            isEnabled = isEnabled,
            hasUserChoice = true
        )
    }
}
