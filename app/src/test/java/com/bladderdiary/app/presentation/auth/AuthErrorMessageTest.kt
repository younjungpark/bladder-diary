package com.bladderdiary.app.presentation.auth

import com.bladderdiary.app.data.remote.SupabaseAuthException
import org.junit.Assert.assertEquals
import org.junit.Test

class AuthErrorMessageTest {
    @Test
    fun `로그인 오류는 계정 존재 여부를 구분하지 않는 문구로 변환한다`() {
        val message = authErrorMessage(
            SupabaseAuthException(400, "invalid_credentials"),
            AuthOperation.SIGN_IN
        )

        assertEquals("이메일 또는 비밀번호를 확인해주세요.", message)
    }

    @Test
    fun `rate limit 오류는 재시도 안내로 변환한다`() {
        val message = authErrorMessage(
            SupabaseAuthException(429, "over_email_send_rate_limit"),
            AuthOperation.RESEND_CONFIRMATION
        )

        assertEquals("요청이 너무 많습니다. 잠시 기다린 뒤 다시 시도해주세요.", message)
    }

    @Test
    fun `만료 callback은 새 메일 요청 안내로 변환한다`() {
        val message = authErrorMessage(
            SupabaseAuthException(400, "invalid_or_expired_callback"),
            AuthOperation.CALLBACK
        )

        assertEquals("인증 링크가 만료되었거나 유효하지 않습니다. 새 메일을 요청해주세요.", message)
    }
}
