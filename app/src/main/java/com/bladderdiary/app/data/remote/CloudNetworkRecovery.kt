package com.bladderdiary.app.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

internal const val CLOUD_CONNECTION_USER_MESSAGE =
    "클라우드 서버에 연결하지 못했습니다. 네트워크 연결을 확인한 뒤 다시 시도해주세요."

internal class CloudConnectionException(cause: Throwable) :
    IOException(CLOUD_CONNECTION_USER_MESSAGE, cause)

internal fun Throwable.isTransientCloudNetworkFailure(): Boolean {
    var current: Throwable? = this
    while (current != null) {
        if (current is IOException) return true

        val typeName = current::class.java.simpleName.lowercase()
        if (
            typeName.contains("timeout") ||
            typeName.contains("connect") ||
            typeName.contains("unknownhost") ||
            typeName.contains("unresolvedaddress")
        ) {
            return true
        }
        current = current.cause
    }
    return false
}

internal suspend fun <T> retryTransientCloudCall(
    operation: String,
    maxAttempts: Int = 2,
    retryDelayMs: Long = 800L,
    diagnosticLog: (String) -> Unit = {},
    block: suspend () -> T
): T {
    require(maxAttempts > 0)

    var attempt = 1
    while (true) {
        try {
            val result = block()
            if (attempt > 1) {
                diagnosticLog("operation=$operation recovered attempt=$attempt/$maxAttempts")
            }
            return result
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (!error.isTransientCloudNetworkFailure()) throw error

            val shouldRetry = attempt < maxAttempts
            diagnosticLog(
                "operation=$operation failed attempt=$attempt/$maxAttempts " +
                    "error=${error.safeTypeName()} retry=$shouldRetry"
            )
            if (!shouldRetry) throw CloudConnectionException(error)

            delay(retryDelayMs * attempt)
            attempt++
        }
    }
}

internal fun Throwable.safeTypeName(): String {
    var current: Throwable = this
    while (current.cause != null) {
        current = current.cause ?: break
    }
    return current::class.java.simpleName.ifBlank { "UnknownError" }
}
