package com.bladderdiary.app.presentation.auth

import com.bladderdiary.app.data.remote.SupabaseAuthException
import java.io.IOException

internal enum class AuthOperation {
    SIGN_IN,
    SIGN_UP,
    RESEND_CONFIRMATION,
    REQUEST_PASSWORD_RESET,
    UPDATE_PASSWORD,
    CALLBACK,
    OAUTH
}

internal fun authErrorMessage(error: Throwable?, operation: AuthOperation): String {
    if (error == null) return operation.fallbackMessage()
    if (error is IOException || error.isNetworkFailure()) {
        return "네트워크 연결을 확인한 뒤 다시 시도해주세요."
    }

    val authError = error as? SupabaseAuthException
    val code = authError?.errorCode.orEmpty().lowercase()
    if (authError?.statusCode == 429 || code.contains("rate_limit")) {
        return "요청이 너무 많습니다. 잠시 기다린 뒤 다시 시도해주세요."
    }

    return when {
        code == "email_not_confirmed" ->
            "이메일 확인이 필요합니다. 받은편지함을 확인해주세요."

        code == "invalid_credentials" ->
            "이메일 또는 비밀번호를 확인해주세요."

        code == "weak_password" ->
            "비밀번호가 보안 정책을 충족하지 않습니다. 더 긴 비밀번호를 사용해주세요."

        code == "same_password" ->
            "기존 비밀번호와 다른 비밀번호를 입력해주세요."

        code.contains("expired") || code.contains("invalid_token") ||
            code.contains("invalid_or_expired_callback") ->
            "인증 링크가 만료되었거나 유효하지 않습니다. 새 메일을 요청해주세요."

        code == "missing_access_token" || code == "invalid_callback" ||
            code.startsWith("unsupported_callback_type") ->
            "지원하지 않거나 잘못된 인증 링크입니다. 로그인 화면에서 다시 시도해주세요."

        else -> operation.fallbackMessage()
    }
}

private fun Throwable.isNetworkFailure(): Boolean {
    val name = javaClass.simpleName.lowercase()
    return name.contains("timeout") ||
        name.contains("connect") ||
        name.contains("unresolvedaddress")
}

private fun AuthOperation.fallbackMessage(): String = when (this) {
    AuthOperation.SIGN_IN -> "로그인하지 못했습니다. 입력 내용을 확인하고 다시 시도해주세요."

    AuthOperation.SIGN_UP -> "회원가입 요청을 처리하지 못했습니다. 잠시 후 다시 시도해주세요."

    AuthOperation.RESEND_CONFIRMATION -> "인증 메일을 다시 보내지 못했습니다. 잠시 후 다시 시도해주세요."

    AuthOperation.REQUEST_PASSWORD_RESET ->
        "비밀번호 재설정 메일 요청을 처리하지 못했습니다. 잠시 후 다시 시도해주세요."

    AuthOperation.UPDATE_PASSWORD -> "비밀번호를 변경하지 못했습니다. 링크를 다시 확인해주세요."

    AuthOperation.CALLBACK -> "인증 링크를 처리하지 못했습니다. 로그인 화면에서 다시 시도해주세요."

    AuthOperation.OAUTH -> "소셜 로그인 처리에 실패했습니다. 다시 시도해주세요."
}
