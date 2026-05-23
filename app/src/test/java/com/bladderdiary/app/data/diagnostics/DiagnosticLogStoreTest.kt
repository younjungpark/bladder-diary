package com.bladderdiary.app.data.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DiagnosticLogStoreTest {
    @Test
    fun `진단 로그는 한 줄 항목으로 안전하게 내보낸다`() {
        val tempDir = Files.createTempDirectory("bladder-diary-diagnostics").toFile()
        try {
            val store = DiagnosticLogStore(
                logFile = File(tempDir, "diagnostics.log"),
                clock = { "2026-05-23T00:00:00Z" }
            )

            store.append(
                tag = "BladderDiaryStartup",
                message = "Application start\nnext line",
                error = IllegalStateException("Google Play\rcheck failed")
            )

            val exported = store.readForExport()

            assertTrue(exported.contains("# BladderDiary diagnostic log"))
            assertTrue(
                exported.contains(
                    "2026-05-23T00:00:00Z BladderDiaryStartup: " +
                        "Application start next line error=IllegalStateException: " +
                        "Google Play check failed"
                )
            )
            assertFalse(exported.contains("Application start\nnext line"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `진단 로그가 없어도 내보내기 내용을 만든다`() {
        val tempDir = Files.createTempDirectory("bladder-diary-empty-diagnostics").toFile()
        try {
            val store = DiagnosticLogStore(
                logFile = File(tempDir, "diagnostics.log"),
                clock = { "2026-05-23T00:00:00Z" }
            )

            val exported = store.readForExport()

            assertTrue(exported.contains("진단 로그가 아직 없습니다."))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
