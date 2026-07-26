package com.bladderdiary.app.data.remote

import com.bladderdiary.app.domain.model.AuthCallbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SupabaseAuthCallbackTest {
    @Test
    fun `가입 확인 callback 종류를 구분한다`() {
        val callback = parseAuthCallback(
            "bladderdiary://auth/callback#access_token=test&refresh_token=refresh&type=signup"
        )

        assertEquals(AuthCallbackType.EMAIL_CONFIRMATION, callback.type)
    }

    @Test
    fun `비밀번호 복구 callback 종류를 구분한다`() {
        val callback = parseAuthCallback(
            "bladderdiary://auth/callback#access_token=test&refresh_token=refresh&type=recovery"
        )

        assertEquals(AuthCallbackType.PASSWORD_RECOVERY, callback.type)
    }

    @Test
    fun `종류가 없는 기존 OAuth callback을 유지한다`() {
        val callback = parseAuthCallback(
            "bladderdiary://auth/callback#access_token=test&refresh_token=refresh"
        )

        assertEquals(AuthCallbackType.OAUTH, callback.type)
    }

    @Test
    fun `OAuth 시도 ID를 redirect에 추가하고 callback에서 복원한다`() {
        val redirectUri = buildOAuthRedirectUri(
            redirectUri = "bladderdiary://auth/callback",
            attemptId = "attempt-21"
        )
        val callback = parseAuthCallback(
            "$redirectUri#access_token=test&refresh_token=refresh"
        )

        assertEquals(
            "bladderdiary://auth/callback?oauth_attempt_id=attempt-21",
            redirectUri
        )
        assertEquals("attempt-21", callback.oauthAttemptId)
    }

    @Test
    fun `인증 실패 callback도 token 없이 시도 ID와 오류를 구분한다`() {
        val envelope = parseAuthCallbackEnvelope(
            "bladderdiary://auth/callback?oauth_attempt_id=attempt-21&error=access_denied"
        )

        assertEquals(AuthCallbackType.OAUTH, envelope.type)
        assertEquals("attempt-21", envelope.oauthAttemptId)
        assertEquals("access_denied", envelope.errorCode)
    }

    @Test
    fun `token 없는 callback과 지원하지 않는 종류를 거부한다`() {
        assertThrows(SupabaseAuthException::class.java) {
            parseAuthCallback("bladderdiary://auth/callback?type=signup")
        }
        assertThrows(SupabaseAuthException::class.java) {
            parseAuthCallback(
                "bladderdiary://auth/callback#access_token=test&type=magiclink"
            )
        }
    }

    @Test
    fun `다른 scheme의 callback을 거부한다`() {
        assertThrows(SupabaseAuthException::class.java) {
            parseAuthCallback("https://example.com/callback#access_token=test")
        }
    }
}
