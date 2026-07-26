package com.bladderdiary.app.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bladderdiary.app.MainActivity
import com.bladderdiary.app.domain.model.AuthAccount
import com.bladderdiary.app.domain.model.AuthCallbackType
import com.bladderdiary.app.domain.model.AuthRepository
import com.bladderdiary.app.domain.model.SocialProvider
import com.bladderdiary.app.domain.model.VoidingRepository
import com.bladderdiary.app.domain.model.toAuthAccount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

enum class AuthScreenMode {
    LOGIN,
    SIGN_UP,
    EMAIL_CONFIRMATION,
    FORGOT_PASSWORD,
    RESET_PASSWORD
}

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val passwordConfirmation: String = "",
    val screenMode: AuthScreenMode = AuthScreenMode.LOGIN,
    val isPasswordVisible: Boolean = false,
    val isPasswordConfirmationVisible: Boolean = false,
    val emailError: String? = null,
    val passwordError: String? = null,
    val passwordConfirmationError: String? = null,
    val isLoading: Boolean = false,
    val isOAuthLoading: Boolean = false,
    val isCallbackLoading: Boolean = false,
    val pendingProvider: SocialProvider? = null,
    val isLoggedIn: Boolean = false,
    val currentAccount: AuthAccount? = null,
    val isDeletingAccount: Boolean = false,
    val errorMessage: String? = null,
    val oauthErrorMessage: String? = null,
    val accountDeletionErrorMessage: String? = null,
    val infoMessage: String? = null
)

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val voidingRepository: VoidingRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()
    private var hydratedUserId: String? = null
    private var activeOAuthAttempt: OAuthAttempt? = null
    private val authCallbackMutex = Mutex()
    private val queuedAuthCallbackCount = AtomicInteger()

    init {
        authRepository.sessionFlow.combine(
            voidingRepository.observeCloudSyncPreference()
        ) { session, cloudSyncPreference ->
            session to cloudSyncPreference
        }
            .onEach { (session, cloudSyncPreference) ->
                _uiState.value = _uiState.value.copy(
                    isLoggedIn = session != null,
                    currentAccount = session?.toAuthAccount(),
                    isDeletingAccount = if (session == null) {
                        false
                    } else {
                        _uiState.value.isDeletingAccount
                    }
                )
                if (session == null) {
                    debugTrace("sessionFlow: no active session")
                    hydratedUserId = null
                } else if (!cloudSyncPreference.isEnabled) {
                    debugTrace("sessionFlow: cloud sync disabled")
                    hydratedUserId = null
                } else if (hydratedUserId != session.userId) {
                    debugTrace("sessionFlow: hydrate start")
                    hydratedUserId = session.userId
                    val hydrateResult = voidingRepository.fetchAndSyncAll()
                    if (hydrateResult.isSuccess) {
                        debugTrace("sessionFlow: hydrate success")
                    } else {
                        debugTrace(
                            "sessionFlow: hydrate failed",
                            hydrateResult.exceptionOrNull()
                        )
                    }
                }
            }
            .launchIn(viewModelScope)

        MainActivity.authCallbackFlow
            .onEach { callbackUrl ->
                handleAuthCallback(callbackUrl)
            }
            .launchIn(viewModelScope)

        MainActivity.authBrowserClosedFlow
            .onEach {
                handleOAuthBrowserClosed()
            }
            .launchIn(viewModelScope)
    }

    fun onEmailChange(value: String) {
        _uiState.value = _uiState.value.copy(
            email = value,
            emailError = null,
            errorMessage = null,
            infoMessage = null
        )
    }

    fun onPasswordChange(value: String) {
        _uiState.value = _uiState.value.copy(
            password = value,
            passwordError = null,
            passwordConfirmationError = null,
            errorMessage = null
        )
    }

    fun onPasswordConfirmationChange(value: String) {
        _uiState.value = _uiState.value.copy(
            passwordConfirmation = value,
            passwordConfirmationError = null,
            errorMessage = null
        )
    }

    fun togglePasswordVisibility() {
        _uiState.value = _uiState.value.copy(
            isPasswordVisible = !_uiState.value.isPasswordVisible
        )
    }

    fun togglePasswordConfirmationVisibility() {
        _uiState.value = _uiState.value.copy(
            isPasswordConfirmationVisible = !_uiState.value.isPasswordConfirmationVisible
        )
    }

    fun showLogin() = showMode(AuthScreenMode.LOGIN)

    fun showSignUp() = showMode(AuthScreenMode.SIGN_UP)

    fun showForgotPassword() = showMode(AuthScreenMode.FORGOT_PASSWORD)

    fun editEmailFromConfirmation() = showMode(AuthScreenMode.SIGN_UP)

    fun switchMode(isLoginMode: Boolean) {
        showMode(if (isLoginMode) AuthScreenMode.LOGIN else AuthScreenMode.SIGN_UP)
    }

    private fun showMode(mode: AuthScreenMode) {
        _uiState.value = _uiState.value.copy(
            screenMode = mode,
            password = "",
            passwordConfirmation = "",
            isPasswordVisible = false,
            isPasswordConfirmationVisible = false,
            emailError = null,
            passwordError = null,
            passwordConfirmationError = null,
            errorMessage = null,
            oauthErrorMessage = null,
            infoMessage = null
        )
    }

    fun submit() {
        val current = _uiState.value
        if (current.isLoading || current.isOAuthLoading || current.isCallbackLoading) return
        if (current.screenMode == AuthScreenMode.EMAIL_CONFIRMATION) return

        val needsPassword = current.screenMode != AuthScreenMode.FORGOT_PASSWORD
        val needsPasswordPolicy = current.screenMode in setOf(
            AuthScreenMode.SIGN_UP,
            AuthScreenMode.RESET_PASSWORD
        )
        val needsConfirmation = needsPasswordPolicy
        val emailError = if (current.screenMode == AuthScreenMode.RESET_PASSWORD) {
            null
        } else {
            validateEmail(current.email)
        }
        val passwordError = if (needsPassword) {
            validatePassword(current.password, requirePolicy = needsPasswordPolicy)
        } else {
            null
        }
        val confirmationError = if (needsConfirmation) {
            validatePasswordConfirmation(current.password, current.passwordConfirmation)
        } else {
            null
        }
        if (emailError != null || passwordError != null || confirmationError != null) {
            _uiState.value = current.copy(
                emailError = emailError,
                passwordError = passwordError,
                passwordConfirmationError = confirmationError,
                errorMessage = null,
                oauthErrorMessage = null,
                infoMessage = null
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            isLoading = true,
            errorMessage = null,
            oauthErrorMessage = null,
            infoMessage = null
        )
        viewModelScope.launch {
            when (current.screenMode) {
                AuthScreenMode.LOGIN -> submitSignIn(current)
                AuthScreenMode.SIGN_UP -> submitSignUp(current)
                AuthScreenMode.FORGOT_PASSWORD -> submitPasswordResetRequest(current)
                AuthScreenMode.RESET_PASSWORD -> submitPasswordUpdate(current)
                AuthScreenMode.EMAIL_CONFIRMATION -> Unit
            }
        }
    }

    fun resendSignupConfirmation() {
        val current = _uiState.value
        if (current.isLoading || current.screenMode != AuthScreenMode.EMAIL_CONFIRMATION) return
        val emailError = validateEmail(current.email)
        if (emailError != null) {
            _uiState.value = current.copy(emailError = emailError)
            return
        }

        _uiState.value = _uiState.value.copy(
            isLoading = true,
            errorMessage = null,
            infoMessage = null
        )
        viewModelScope.launch {
            val result = authRepository.resendSignupConfirmation(current.email.trim())
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                errorMessage = result.exceptionOrNull()?.let {
                    authErrorMessage(it, AuthOperation.RESEND_CONFIRMATION)
                },
                infoMessage = if (result.isSuccess) {
                    "인증 메일을 다시 요청했습니다. 잠시 후 받은편지함을 확인해주세요."
                } else {
                    null
                }
            )
        }
    }

    private suspend fun submitSignIn(current: AuthUiState) {
        val result = authRepository.signIn(current.email.trim(), current.password)
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            errorMessage = result.exceptionOrNull()?.let {
                authErrorMessage(it, AuthOperation.SIGN_IN)
            },
            infoMessage = null
        )
    }

    private suspend fun submitSignUp(current: AuthUiState) {
        val result = authRepository.signUp(current.email.trim(), current.password)
        val signUpResult = result.getOrNull()
        if (signUpResult?.isEmailConfirmationRequired == true) {
            _uiState.value = _uiState.value.copy(
                screenMode = AuthScreenMode.EMAIL_CONFIRMATION,
                isLoading = false,
                password = "",
                passwordConfirmation = "",
                errorMessage = null,
                infoMessage = "회원가입 요청이 처리되었습니다. 받은편지함에서 이메일을 확인해주세요."
            )
        } else {
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                errorMessage = result.exceptionOrNull()?.let {
                    authErrorMessage(it, AuthOperation.SIGN_UP)
                },
                infoMessage = null
            )
        }
    }

    private suspend fun submitPasswordResetRequest(current: AuthUiState) {
        val result = authRepository.requestPasswordReset(current.email.trim())
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            errorMessage = result.exceptionOrNull()?.let {
                authErrorMessage(it, AuthOperation.REQUEST_PASSWORD_RESET)
            },
            infoMessage = if (result.isSuccess) {
                "가입된 계정이라면 비밀번호 재설정 메일이 전송됩니다. 받은편지함을 확인해주세요."
            } else {
                null
            }
        )
    }

    private suspend fun submitPasswordUpdate(current: AuthUiState) {
        val result = authRepository.updatePassword(current.password)
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            password = if (result.isSuccess) "" else _uiState.value.password,
            passwordConfirmation = if (result.isSuccess) {
                ""
            } else {
                _uiState.value.passwordConfirmation
            },
            errorMessage = result.exceptionOrNull()?.let {
                authErrorMessage(it, AuthOperation.UPDATE_PASSWORD)
            },
            infoMessage = null
        )
    }

    fun signInWithSocial(provider: SocialProvider) {
        val current = _uiState.value
        if (current.isLoading || current.isOAuthLoading || current.isCallbackLoading) return
        val attempt = OAuthAttempt(
            id = UUID.randomUUID().toString(),
            provider = provider
        )
        activeOAuthAttempt = attempt
        _uiState.value = _uiState.value.copy(
            isOAuthLoading = true,
            pendingProvider = attempt.provider,
            errorMessage = null,
            oauthErrorMessage = null,
            infoMessage = null
        )
        viewModelScope.launch {
            val result = authRepository.signInWithSocial(provider, attempt.id)
            if (result.isFailure && activeOAuthAttempt?.id == attempt.id) {
                activeOAuthAttempt = null
                _uiState.value = _uiState.value.copy(
                    isOAuthLoading = false,
                    pendingProvider = null,
                    oauthErrorMessage = authErrorMessage(
                        result.exceptionOrNull(),
                        AuthOperation.OAUTH
                    )
                )
            }
        }
    }

    internal fun handleOAuthBrowserClosed() {
        val cancelledAttempt = activeOAuthAttempt
        activeOAuthAttempt = null
        if (cancelledAttempt != null) {
            _uiState.value = _uiState.value.copy(
                isOAuthLoading = false,
                pendingProvider = null,
                errorMessage = null,
                oauthErrorMessage = null,
                infoMessage = "로그인이 취소되었습니다."
            )
        }
        viewModelScope.launch {
            val result = authRepository.cancelPendingSocialSignIn(cancelledAttempt?.id)
            if (result.isFailure && activeOAuthAttempt == null) {
                _uiState.value = _uiState.value.copy(
                    infoMessage = null,
                    oauthErrorMessage = authErrorMessage(
                        result.exceptionOrNull(),
                        AuthOperation.OAUTH
                    )
                )
            }
        }
    }

    internal fun handleAuthCallback(callbackUrl: String) {
        queuedAuthCallbackCount.incrementAndGet()
        viewModelScope.launch {
            authCallbackMutex.withLock {
                try {
                    processAuthCallback(callbackUrl)
                } finally {
                    queuedAuthCallbackCount.decrementAndGet()
                }
            }
        }
    }

    private suspend fun processAuthCallback(callbackUrl: String) {
        val wasOAuthLoading = _uiState.value.isOAuthLoading
        _uiState.value = _uiState.value.copy(isCallbackLoading = true)
        val result = authRepository.handleAuthCallback(callbackUrl)
        val callback = result.getOrNull()
        if (callback?.isIgnored == true) {
            handleIgnoredAuthCallback()
        } else if (callback?.type == AuthCallbackType.PASSWORD_RECOVERY) {
            activeOAuthAttempt = null
            _uiState.value = _uiState.value.copy(
                screenMode = AuthScreenMode.RESET_PASSWORD,
                isCallbackLoading = false,
                isOAuthLoading = false,
                pendingProvider = null,
                password = "",
                passwordConfirmation = "",
                errorMessage = null,
                oauthErrorMessage = null,
                infoMessage = "새 비밀번호를 입력해주세요."
            )
        } else if (result.isSuccess) {
            activeOAuthAttempt = null
            _uiState.value = _uiState.value.copy(
                isCallbackLoading = false,
                isOAuthLoading = false,
                pendingProvider = null,
                errorMessage = null,
                oauthErrorMessage = null,
                infoMessage = null
            )
        } else {
            activeOAuthAttempt = null
            val message = authErrorMessage(
                result.exceptionOrNull(),
                if (wasOAuthLoading) AuthOperation.OAUTH else AuthOperation.CALLBACK
            )
            _uiState.value = _uiState.value.copy(
                isCallbackLoading = false,
                isOAuthLoading = false,
                pendingProvider = null,
                errorMessage = if (wasOAuthLoading) null else message,
                oauthErrorMessage = if (wasOAuthLoading) message else null,
                infoMessage = null
            )
        }
    }

    private suspend fun handleIgnoredAuthCallback() {
        if (queuedAuthCallbackCount.get() > 1) return
        val interruptedAttempt = activeOAuthAttempt
        activeOAuthAttempt = null
        _uiState.value = _uiState.value.copy(
            isCallbackLoading = false,
            isOAuthLoading = false,
            pendingProvider = null,
            errorMessage = null,
            oauthErrorMessage = null,
            infoMessage = if (interruptedAttempt == null) {
                _uiState.value.infoMessage
            } else {
                "이전 로그인 응답을 무시했습니다. 다시 시도해주세요."
            }
        )
        if (interruptedAttempt == null) return
        val cancelResult = authRepository.cancelPendingSocialSignIn(interruptedAttempt.id)
        if (cancelResult.isFailure && activeOAuthAttempt == null) {
            _uiState.value = _uiState.value.copy(
                infoMessage = null,
                oauthErrorMessage = authErrorMessage(
                    cancelResult.exceptionOrNull(),
                    AuthOperation.OAUTH
                )
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authRepository.signOut()
        }
    }

    fun deleteAccountData() {
        if (_uiState.value.isDeletingAccount) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isDeletingAccount = true,
                accountDeletionErrorMessage = null,
                errorMessage = null,
                oauthErrorMessage = null,
                infoMessage = null
            )

            val result = authRepository.deleteAccountData()
            if (result.isSuccess) {
                _uiState.value = _uiState.value.copy(
                    isDeletingAccount = false,
                    accountDeletionErrorMessage = null
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    isDeletingAccount = false,
                    accountDeletionErrorMessage = result.exceptionOrNull()?.message
                        ?: "회원탈퇴 처리에 실패했습니다."
                )
            }
        }
    }

    fun consumeAccountDeletionError() {
        _uiState.value = _uiState.value.copy(accountDeletionErrorMessage = null)
    }

    companion object {
        fun factory(
            authRepository: AuthRepository,
            voidingRepository: VoidingRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AuthViewModel(authRepository, voidingRepository) as T
        }
    }
}

private data class OAuthAttempt(val id: String, val provider: SocialProvider)

private fun debugTrace(message: String, throwable: Throwable? = null) {
    println("[AuthViewModel] $message")
    throwable?.printStackTrace()
}
