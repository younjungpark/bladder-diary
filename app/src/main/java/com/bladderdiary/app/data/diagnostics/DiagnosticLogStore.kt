package com.bladderdiary.app.data.diagnostics

import android.content.Context
import android.util.Log
import kotlinx.datetime.Clock
import java.io.File

class DiagnosticLogStore(
    private val logFile: File,
    private val clock: () -> String = { Clock.System.now().toString() }
) {
    constructor(context: Context) : this(
        logFile = File(
            context.applicationContext.filesDir,
            "diagnostics/bladder-diary-diagnostics.log"
        )
    )

    private val lock = Any()

    fun append(tag: String, message: String, error: Throwable? = null) {
        val entry = buildString {
            append(clock())
            append(" ")
            append(tag.sanitize(maxLength = MAX_TAG_LENGTH))
            append(": ")
            append(message.sanitize())
            error?.let { throwable ->
                append(" error=")
                append(throwable::class.java.simpleName)
                throwable.message?.sanitize()?.takeIf { it.isNotBlank() }?.let { errorMessage ->
                    append(": ")
                    append(errorMessage)
                }
            }
            append('\n')
        }

        synchronized(lock) {
            runCatching {
                logFile.parentFile?.mkdirs()
                trimIfNeeded()
                logFile.appendText(entry, Charsets.UTF_8)
            }.onFailure { failure ->
                Log.w(TAG, "Failed to append diagnostic log", failure)
            }
        }
    }

    fun readForExport(): String = synchronized(lock) {
        runCatching {
            buildString {
                appendLine("# BladderDiary diagnostic log")
                appendLine("# Exported at ${clock()}")
                appendLine("# 건강 기록 본문, 백업 비밀번호, 액세스 토큰은 기록하지 않습니다.")
                appendLine()
                if (logFile.exists()) {
                    append(logFile.readText(Charsets.UTF_8))
                } else {
                    appendLine("진단 로그가 아직 없습니다.")
                }
            }
        }.getOrElse { failure ->
            "진단 로그를 읽지 못했습니다: ${failure.message.orEmpty().sanitize()}\n"
        }
    }

    private fun trimIfNeeded() {
        if (!logFile.exists() || logFile.length() <= MAX_LOG_BYTES) return

        val trimmedText = logFile.readText(Charsets.UTF_8).takeLast(TRIMMED_LOG_CHARS)
        logFile.writeText(
            "Older diagnostic log entries were trimmed.\n$trimmedText",
            Charsets.UTF_8
        )
    }

    private fun String.sanitize(maxLength: Int = MAX_MESSAGE_LENGTH): String {
        val normalized = replace('\n', ' ').replace('\r', ' ').trim()
        return if (normalized.length <= maxLength) {
            normalized
        } else {
            normalized.take(maxLength) + "..."
        }
    }

    private companion object {
        private const val TAG = "DiagnosticLogStore"
        private const val MAX_TAG_LENGTH = 64
        private const val MAX_MESSAGE_LENGTH = 500
        private const val MAX_LOG_BYTES = 128 * 1024
        private const val TRIMMED_LOG_CHARS = 96 * 1024
    }
}
