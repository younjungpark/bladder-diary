package com.bladderdiary.app.domain.model

data class AuthResult(val userId: String)

data class SignUpResult(val userId: String?, val isEmailConfirmationRequired: Boolean)

enum class AuthCallbackType {
    OAUTH,
    EMAIL_CONFIRMATION,
    PASSWORD_RECOVERY
}

data class AuthCallbackResult(
    val type: AuthCallbackType,
    val userId: String? = null,
    val isIgnored: Boolean = false
)
