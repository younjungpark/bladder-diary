package com.bladderdiary.app.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionStoreOAuthAttemptPolicyTest {
    @Test
    fun `취소된 이전 시도는 현재 재시도 상태를 지우지 않는다`() {
        assertFalse(
            shouldClearPendingOAuthAttempt(
                currentAttemptId = "attempt-2",
                expectedAttemptId = "attempt-1"
            )
        )
    }

    @Test
    fun `현재 시도만 비교 후 지운다`() {
        assertTrue(
            shouldClearPendingOAuthAttempt(
                currentAttemptId = "attempt-2",
                expectedAttemptId = "attempt-2"
            )
        )
    }
}
