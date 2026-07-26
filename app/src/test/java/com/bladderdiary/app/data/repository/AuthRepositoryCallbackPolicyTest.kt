package com.bladderdiary.app.data.repository

import com.bladderdiary.app.data.remote.PendingOAuthAttempt
import com.bladderdiary.app.data.remote.SupabaseAuthException
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class AuthRepositoryCallbackPolicyTest {
    @Test
    fun `활성 OAuth 시도와 같은 제공자의 callback을 허용한다`() {
        validateOAuthCallbackAttempt(
            pendingAttempt = PendingOAuthAttempt(provider = "google", attemptId = "attempt-2"),
            callbackAttemptId = "attempt-2",
            hasActiveSession = false
        )
    }

    @Test
    fun `취소된 시도의 늦은 callback을 거부한다`() {
        val error = expectAuthFailure {
            validateOAuthCallbackAttempt(
                pendingAttempt = null,
                callbackAttemptId = "attempt-1",
                hasActiveSession = false
            )
        }

        assertEquals("oauth_attempt_not_active", error.errorCode)
    }

    @Test
    fun `같은 제공자 재시도 중 이전 callback을 거부한다`() {
        val error = expectAuthFailure {
            validateOAuthCallbackAttempt(
                pendingAttempt = PendingOAuthAttempt(
                    provider = "google",
                    attemptId = "attempt-2"
                ),
                callbackAttemptId = "attempt-1",
                hasActiveSession = false
            )
        }

        assertEquals("oauth_attempt_mismatch", error.errorCode)
    }

    @Test
    fun `다른 제공자의 이전 callback도 현재 시도와 ID가 다르면 거부한다`() {
        val error = expectAuthFailure {
            validateOAuthCallbackAttempt(
                pendingAttempt = PendingOAuthAttempt(
                    provider = "kakao",
                    attemptId = "attempt-2"
                ),
                callbackAttemptId = "attempt-1",
                hasActiveSession = false
            )
        }

        assertEquals("oauth_attempt_mismatch", error.errorCode)
    }

    @Test
    fun `정상 세션이 있으면 늦은 callback을 거부한다`() {
        val error = expectAuthFailure {
            validateOAuthCallbackAttempt(
                pendingAttempt = PendingOAuthAttempt(
                    provider = "google",
                    attemptId = "attempt-1"
                ),
                callbackAttemptId = "attempt-1",
                hasActiveSession = true
            )
        }

        assertEquals("active_session_exists", error.errorCode)
    }

    private fun expectAuthFailure(block: () -> Unit): SupabaseAuthException {
        try {
            block()
            fail("SupabaseAuthException이 필요합니다.")
        } catch (error: SupabaseAuthException) {
            return error
        }
        error("도달할 수 없습니다.")
    }
}
