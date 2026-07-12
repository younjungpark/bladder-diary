package com.bladderdiary.app.presentation.auth

internal const val MIN_PASSWORD_LENGTH = 6

internal fun validateEmail(email: String): String? {
    val normalized = email.trim()
    return when {
        normalized.isEmpty() -> "이메일을 입력해주세요."
        !EMAIL_PATTERN.matches(normalized) -> "올바른 이메일 형식으로 입력해주세요."
        else -> null
    }
}

internal fun validatePassword(password: String, requirePolicy: Boolean): String? = when {
    password.isEmpty() -> "비밀번호를 입력해주세요."

    requirePolicy && password.length < MIN_PASSWORD_LENGTH ->
        "비밀번호는 ${MIN_PASSWORD_LENGTH}자 이상 입력해주세요."

    else -> null
}

internal fun validatePasswordConfirmation(password: String, confirmation: String): String? = when {
    confirmation.isEmpty() -> "비밀번호 확인을 입력해주세요."
    password != confirmation -> "비밀번호가 서로 일치하지 않습니다."
    else -> null
}

private val EMAIL_PATTERN = Regex(
    pattern = "^[A-Z0-9.!#${'$'}%&'*+/=?^_`{|}~-]+@" +
        "[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?" +
        "(?:\\.[A-Z0-9](?:[A-Z0-9-]{0,61}[A-Z0-9])?)+${'$'}",
    option = RegexOption.IGNORE_CASE
)
