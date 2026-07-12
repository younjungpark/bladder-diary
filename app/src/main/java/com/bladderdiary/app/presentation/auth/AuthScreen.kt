package com.bladderdiary.app.presentation.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bladderdiary.app.domain.model.AuthAccount
import com.bladderdiary.app.domain.model.SocialProvider
import com.bladderdiary.app.presentation.privacy.SensitiveCloudNoticeAcknowledgementBlock

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    isCloudDataNoticeAcknowledged: Boolean,
    onAcknowledgeCloudDataNotice: () -> Unit,
    onShowCloudDataNotice: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val isCompactWidth = configuration.screenWidthDp <= 390
    val isCompactHeight = configuration.screenHeightDp <= 780
    val headerGap = if (isCompactHeight) 14.dp else 18.dp
    val sectionGap = if (isCompactHeight) 20.dp else 28.dp
    val scrollState = rememberScrollState()
    val primaryGlow = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f)
    val secondaryGlow = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.22f)
    val tertiaryGlow = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.08f)
    val isAuthBusy = state.isLoading || state.isOAuthLoading || state.isCallbackLoading

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                )
            )
            .drawBehind {
                drawCircle(
                    color = primaryGlow,
                    radius = size.minDimension * 0.35f,
                    center = Offset(size.width * 0.1f, size.height * 0.18f)
                )
                drawCircle(
                    color = secondaryGlow,
                    radius = size.minDimension * 0.28f,
                    center = Offset(size.width * 0.9f, size.height * 0.14f)
                )
                drawCircle(
                    color = tertiaryGlow,
                    radius = size.minDimension * 0.42f,
                    center = Offset(size.width * 0.55f, size.height * 1.05f)
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .imePadding()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    horizontal = if (isCompactWidth) 18.dp else 24.dp,
                    vertical = if (isCompactHeight) 18.dp else 24.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 8.dp
            ) {
                Text(
                    text = "BLADDER DIARY",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(headerGap))

            Text(
                text = "하루의 배뇨 기록을\n차분하게 이어가세요",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 10.dp))

            Text(
                text = "Google, 카카오 또는 이메일 중 편한 방법으로 시작할 수 있습니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(if (isCompactWidth) 1f else 0.9f)
            )

            Spacer(modifier = Modifier.height(sectionGap))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(32.dp),
                shadowElevation = 12.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isCompactWidth) 18.dp else 22.dp,
                            vertical = if (isCompactHeight) 20.dp else 24.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = authTitle(state.screenMode),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = authSubtitle(state.screenMode),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    ExistingAccountNotice(
                        account = state.rememberedAccount,
                        isAccountSwitchArmed = state.isAccountSwitchArmed,
                        isAuthLoading = isAuthBusy,
                        onArmAccountSwitch = viewModel::armAccountSwitch,
                        onCancelAccountSwitch = viewModel::cancelPendingAccountSwitch
                    )

                    SensitiveCloudNoticeAcknowledgementBlock(
                        isAcknowledged = isCloudDataNoticeAcknowledged,
                        isEnabled = !isAuthBusy,
                        onAcknowledge = onAcknowledgeCloudDataNotice,
                        onShowDetails = onShowCloudDataNotice
                    )

                    val rememberedProvider = state.rememberedAccount?.normalizedProvider
                    val canStartLogin = !isAuthBusy && isCloudDataNoticeAcknowledged
                    val isGoogleEnabled = canStartLogin && (
                        state.isAccountSwitchArmed ||
                            rememberedProvider == null ||
                            rememberedProvider == SocialProvider.GOOGLE.providerKey
                        )
                    val isKakaoEnabled = canStartLogin && (
                        state.isAccountSwitchArmed ||
                            rememberedProvider == null ||
                            rememberedProvider == SocialProvider.KAKAO.providerKey
                        )

                    if (state.screenMode == AuthScreenMode.LOGIN) {
                        SocialLoginButton(
                            text = if (
                                state.pendingProvider == SocialProvider.GOOGLE &&
                                state.isOAuthLoading
                            ) {
                                if (isCompactWidth) {
                                    "Google 로그인 중"
                                } else {
                                    "Google 로그인 진행 중"
                                }
                            } else {
                                if (isCompactWidth) "Google 로그인" else "Google 계정으로 계속"
                            },
                            icon = Icons.Default.AccountCircle,
                            backgroundColor = Color.White,
                            contentColor = Color(0xFF171D1D),
                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                            loading = state.pendingProvider == SocialProvider.GOOGLE &&
                                state.isOAuthLoading,
                            enabled = isGoogleEnabled,
                            compact = isCompactWidth,
                            onClick = { viewModel.signInWithSocial(SocialProvider.GOOGLE) }
                        )

                        SocialLoginButton(
                            text = if (
                                state.pendingProvider == SocialProvider.KAKAO &&
                                state.isOAuthLoading
                            ) {
                                if (isCompactWidth) {
                                    "카카오 로그인 중"
                                } else {
                                    "카카오 로그인 진행 중"
                                }
                            } else {
                                if (isCompactWidth) "카카오 로그인" else "카카오 계정으로 계속"
                            },
                            icon = Icons.Default.Person,
                            backgroundColor = Color(0xFFFEE500),
                            contentColor = Color(0xFF171D1D),
                            loading = state.pendingProvider == SocialProvider.KAKAO &&
                                state.isOAuthLoading,
                            enabled = isKakaoEnabled,
                            compact = isCompactWidth,
                            onClick = { viewModel.signInWithSocial(SocialProvider.KAKAO) }
                        )

                        AuthDivider()
                    }

                    EmailAuthContent(
                        state = state,
                        enabled = !isAuthBusy && isCloudDataNoticeAcknowledged,
                        onEmailChange = viewModel::onEmailChange,
                        onPasswordChange = viewModel::onPasswordChange,
                        onPasswordConfirmationChange = viewModel::onPasswordConfirmationChange,
                        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
                        onTogglePasswordConfirmationVisibility =
                        viewModel::togglePasswordConfirmationVisibility,
                        onSubmit = viewModel::submit,
                        onShowLogin = viewModel::showLogin,
                        onShowSignUp = viewModel::showSignUp,
                        onShowForgotPassword = viewModel::showForgotPassword,
                        onEditEmail = viewModel::editEmailFromConfirmation,
                        onResendConfirmation = viewModel::resendSignupConfirmation
                    )

                    AuthMessageCard(
                        message = state.oauthErrorMessage ?: state.errorMessage,
                        icon = Icons.Default.ErrorOutline,
                        containerColor = MaterialTheme.colorScheme.errorContainer
                            .copy(alpha = 0.92f),
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )

                    AuthMessageCard(
                        message = state.infoMessage,
                        icon = Icons.Default.Info,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                            .copy(alpha = 0.92f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )

                    if (state.isOAuthLoading || state.isCallbackLoading) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer
                                .copy(alpha = 0.55f),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(
                                text = if (state.isCallbackLoading) {
                                    "인증 링크를 안전하게 확인하고 있습니다."
                                } else {
                                    "브라우저 인증 후 앱으로 다시 돌아오면 자동으로 이어집니다."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (isCompactHeight) 20.dp else 28.dp))
        }
    }
}

@Composable
private fun AuthDivider() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f))
        Text(
            text = "또는",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun EmailAuthContent(
    state: AuthUiState,
    enabled: Boolean,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPasswordConfirmationChange: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onTogglePasswordConfirmationVisibility: () -> Unit,
    onSubmit: () -> Unit,
    onShowLogin: () -> Unit,
    onShowSignUp: () -> Unit,
    onShowForgotPassword: () -> Unit,
    onEditEmail: () -> Unit,
    onResendConfirmation: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val passwordFocusRequester = remember { FocusRequester() }
    val confirmationFocusRequester = remember { FocusRequester() }
    val showEmail = state.screenMode != AuthScreenMode.RESET_PASSWORD &&
        state.screenMode != AuthScreenMode.EMAIL_CONFIRMATION
    val showPassword = state.screenMode in setOf(
        AuthScreenMode.LOGIN,
        AuthScreenMode.SIGN_UP,
        AuthScreenMode.RESET_PASSWORD
    )
    val showConfirmation = state.screenMode in setOf(
        AuthScreenMode.SIGN_UP,
        AuthScreenMode.RESET_PASSWORD
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.screenMode == AuthScreenMode.EMAIL_CONFIRMATION) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "확인할 이메일",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = state.email.trim(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "메일의 확인 링크를 열면 앱으로 돌아와 인증을 마칩니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        if (showEmail) {
            OutlinedTextField(
                value = state.email,
                onValueChange = onEmailChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                singleLine = true,
                label = { Text("이메일") },
                isError = state.emailError != null,
                supportingText = state.emailError?.let { error ->
                    { Text(error) }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = if (showPassword) ImeAction.Next else ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onNext = { passwordFocusRequester.requestFocus() },
                    onDone = {
                        focusManager.clearFocus()
                        onSubmit()
                    }
                )
            )
        }

        if (showPassword) {
            PasswordField(
                value = state.password,
                onValueChange = onPasswordChange,
                label = if (state.screenMode == AuthScreenMode.RESET_PASSWORD) {
                    "새 비밀번호"
                } else {
                    "비밀번호"
                },
                error = state.passwordError,
                isVisible = state.isPasswordVisible,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(passwordFocusRequester),
                imeAction = if (showConfirmation) ImeAction.Next else ImeAction.Done,
                onToggleVisibility = onTogglePasswordVisibility,
                onNext = { confirmationFocusRequester.requestFocus() },
                onDone = {
                    focusManager.clearFocus()
                    onSubmit()
                }
            )
        }

        if (showConfirmation) {
            PasswordField(
                value = state.passwordConfirmation,
                onValueChange = onPasswordConfirmationChange,
                label = "비밀번호 확인",
                error = state.passwordConfirmationError,
                isVisible = state.isPasswordConfirmationVisible,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(confirmationFocusRequester),
                imeAction = ImeAction.Done,
                onToggleVisibility = onTogglePasswordConfirmationVisibility,
                onNext = {},
                onDone = {
                    focusManager.clearFocus()
                    onSubmit()
                }
            )
            Text(
                text = "비밀번호는 ${MIN_PASSWORD_LENGTH}자 이상 입력해주세요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when (state.screenMode) {
            AuthScreenMode.EMAIL_CONFIRMATION -> {
                Button(
                    onClick = onResendConfirmation,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    LoadingButtonLabel(state.isLoading, "인증 메일 다시 보내기")
                }
                OutlinedButton(
                    onClick = onEditEmail,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("이메일 주소 수정")
                }
                TextButton(
                    onClick = onShowLogin,
                    enabled = !state.isLoading,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("로그인으로 돌아가기")
                }
            }

            else -> {
                Button(
                    onClick = onSubmit,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    LoadingButtonLabel(state.isLoading, submitLabel(state.screenMode))
                }
                EmailAuthNavigation(
                    mode = state.screenMode,
                    enabled = !state.isLoading,
                    onShowLogin = onShowLogin,
                    onShowSignUp = onShowSignUp,
                    onShowForgotPassword = onShowForgotPassword
                )
            }
        }
    }
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    isVisible: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    imeAction: ImeAction,
    onToggleVisibility: () -> Unit,
    onNext: () -> Unit,
    onDone: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { message ->
            { Text(message) }
        },
        leadingIcon = {
            Icon(imageVector = Icons.Default.Lock, contentDescription = null)
        },
        trailingIcon = {
            IconButton(onClick = onToggleVisibility, enabled = enabled) {
                Icon(
                    imageVector = if (isVisible) {
                        Icons.Default.VisibilityOff
                    } else {
                        Icons.Default.Visibility
                    },
                    contentDescription = if (isVisible) {
                        "비밀번호 숨기기"
                    } else {
                        "비밀번호 표시"
                    }
                )
            }
        },
        visualTransformation = if (isVisible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(onNext = { onNext() }, onDone = { onDone() })
    )
}

@Composable
private fun LoadingButtonLabel(isLoading: Boolean, label: String) {
    if (isLoading) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = MaterialTheme.colorScheme.onPrimary,
            strokeWidth = 2.dp
        )
    } else {
        Text(label)
    }
}

@Composable
private fun EmailAuthNavigation(
    mode: AuthScreenMode,
    enabled: Boolean,
    onShowLogin: () -> Unit,
    onShowSignUp: () -> Unit,
    onShowForgotPassword: () -> Unit
) {
    when (mode) {
        AuthScreenMode.LOGIN -> Row(modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onShowSignUp, enabled = enabled, modifier = Modifier.weight(1f)) {
                Text("이메일로 회원가입")
            }
            TextButton(
                onClick = onShowForgotPassword,
                enabled = enabled,
                modifier = Modifier.weight(1f)
            ) {
                Text("비밀번호를 잊으셨나요?")
            }
        }

        AuthScreenMode.SIGN_UP,
        AuthScreenMode.FORGOT_PASSWORD -> Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            TextButton(
                onClick = onShowLogin,
                enabled = enabled
            ) {
                Text("로그인으로 돌아가기")
            }
        }

        AuthScreenMode.RESET_PASSWORD -> Unit

        AuthScreenMode.EMAIL_CONFIRMATION -> Unit
    }
}

private fun authTitle(mode: AuthScreenMode): String = when (mode) {
    AuthScreenMode.LOGIN -> "로그인"
    AuthScreenMode.SIGN_UP -> "이메일 회원가입"
    AuthScreenMode.EMAIL_CONFIRMATION -> "이메일을 확인해주세요"
    AuthScreenMode.FORGOT_PASSWORD -> "비밀번호 찾기"
    AuthScreenMode.RESET_PASSWORD -> "새 비밀번호 설정"
}

private fun authSubtitle(mode: AuthScreenMode): String = when (mode) {
    AuthScreenMode.LOGIN -> "소셜 계정이나 이메일로 로그인한 뒤 클라우드 동기화 사용 여부를 선택할 수 있습니다."
    AuthScreenMode.SIGN_UP -> "모든 사용자가 이용할 수 있는 이메일 계정을 만듭니다."
    AuthScreenMode.EMAIL_CONFIRMATION -> "가입을 마치려면 받은편지함의 확인 링크를 열어주세요."
    AuthScreenMode.FORGOT_PASSWORD -> "가입된 계정이라면 재설정 링크를 이메일로 보내드립니다."
    AuthScreenMode.RESET_PASSWORD -> "인증 링크가 확인되었습니다. 안전한 새 비밀번호를 입력해주세요."
}

private fun submitLabel(mode: AuthScreenMode): String = when (mode) {
    AuthScreenMode.LOGIN -> "이메일로 로그인"
    AuthScreenMode.SIGN_UP -> "이메일로 회원가입"
    AuthScreenMode.FORGOT_PASSWORD -> "재설정 메일 보내기"
    AuthScreenMode.RESET_PASSWORD -> "새 비밀번호 저장"
    AuthScreenMode.EMAIL_CONFIRMATION -> ""
}

@Composable
private fun ExistingAccountNotice(
    account: AuthAccount?,
    isAccountSwitchArmed: Boolean,
    isAuthLoading: Boolean,
    onArmAccountSwitch: () -> Unit,
    onCancelAccountSwitch: () -> Unit
) {
    if (account == null) return

    val containerColor = if (isAccountSwitchArmed) {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    }
    val contentColor = if (isAccountSwitchArmed) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isAccountSwitchArmed) "계정 전환 준비됨" else "기존 기록 계정 보호 중",
                style = MaterialTheme.typography.titleSmall,
                color = contentColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = account.summary,
                style = MaterialTheme.typography.bodyLarge,
                color = contentColor,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (isAccountSwitchArmed) {
                    "다음 로그인부터는 다른 계정으로 전환할 수 있습니다. 실수로 바뀌는 일을 막으려면 아래 취소 버튼으로 보호 모드로 되돌려주세요."
                } else {
                    "다른 계정으로 로그인하려면 먼저 아래 버튼으로 계정 전환을 명시적으로 허용해야 합니다."
                },
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.92f)
            )
            if (isAccountSwitchArmed) {
                FilledTonalButton(
                    onClick = onCancelAccountSwitch,
                    enabled = !isAuthLoading
                ) {
                    Text("계정 전환 취소")
                }
            } else {
                OutlinedButton(
                    onClick = onArmAccountSwitch,
                    enabled = !isAuthLoading
                ) {
                    Text("다른 계정으로 로그인")
                }
            }
        }
    }
}

@Composable
private fun AuthMessageCard(
    message: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: Color,
    contentColor: Color
) {
    if (message.isNullOrBlank()) return

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SocialLoginButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    backgroundColor: Color,
    contentColor: Color,
    borderColor: Color? = null,
    loading: Boolean,
    enabled: Boolean,
    compact: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 64.dp else 58.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = backgroundColor,
            contentColor = contentColor,
            disabledContainerColor = backgroundColor.copy(alpha = 0.72f),
            disabledContentColor = contentColor.copy(alpha = 0.5f)
        ),
        shape = RoundedCornerShape(20.dp),
        border = borderColor?.let { BorderStroke(1.dp, it) },
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        contentPadding = PaddingValues(
            horizontal = if (compact) 14.dp else 18.dp,
            vertical = if (compact) 10.dp else 8.dp
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = contentColor.copy(alpha = 0.08f),
                shape = CircleShape
            ) {
                Box(
                    modifier = Modifier.size(30.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = contentColor,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(if (compact) 8.dp else 10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = if (compact) 15.sp else 16.sp,
                    lineHeight = if (compact) 19.sp else 20.sp
                ),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(if (compact) 8.dp else 10.dp))
            Box(modifier = Modifier.size(30.dp))
        }
    }
}
