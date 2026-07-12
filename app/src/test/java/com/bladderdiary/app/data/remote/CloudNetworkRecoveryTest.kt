package com.bladderdiary.app.data.remote

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException

class CloudNetworkRecoveryTest {
    @Test
    fun `일시적 연결 오류는 한 번 재시도한 뒤 성공한다`() = runTest {
        var attempts = 0
        val logs = mutableListOf<String>()

        val result = retryTransientCloudCall(
            operation = "test_read",
            retryDelayMs = 1L,
            diagnosticLog = logs::add
        ) {
            attempts++
            if (attempts == 1) throw ConnectException("secret-refresh-token")
            "ok"
        }

        assertEquals("ok", result)
        assertEquals(2, attempts)
        assertTrue(logs.any { it.contains("retry=true") })
        assertTrue(logs.any { it.contains("recovered") })
        assertFalse(logs.any { it.contains("secret-refresh-token") })
    }

    @Test
    fun `재시도 후에도 연결에 실패하면 사용자용 오류로 변환한다`() = runTest {
        val failure = runCatching {
            retryTransientCloudCall(
                operation = "test_read",
                maxAttempts = 2,
                retryDelayMs = 1L
            ) {
                throw ConnectException("raw endpoint")
            }
        }.exceptionOrNull()

        assertTrue(failure is CloudConnectionException)
        assertEquals(CLOUD_CONNECTION_USER_MESSAGE, failure?.message)
    }

    @Test
    fun `서버 응답 오류는 네트워크 재시도 대상으로 보지 않는다`() = runTest {
        var attempts = 0

        val failure = runCatching {
            retryTransientCloudCall(operation = "test_read") {
                attempts++
                throw IllegalStateException("HTTP 401")
            }
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(1, attempts)
    }
}
