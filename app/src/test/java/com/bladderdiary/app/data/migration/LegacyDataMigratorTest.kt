package com.bladderdiary.app.data.migration

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyDataMigratorTest {
    @Test
    fun `예전 계정 식별자가 있으면 모든 설정을 옮기고 후속 작업 뒤 식별자를 지운다`() = runTest {
        val log = mutableListOf<String>()
        var legacyUserId: String? = "user-a"
        val migrator = LegacyDataMigrator(
            readLegacyUserId = { legacyUserId },
            clearLegacyUserId = {
                log += "clear"
                legacyUserId = null
            },
            settings = listOf(
                RecordingSettings("pin", log),
                RecordingSettings("backup", log)
            ),
            cleanLegacyStorage = { log += "clean" },
            onLegacyUserMigrated = { log += "migrated" }
        )

        val migrated = migrator.run()

        assertTrue(migrated)
        assertEquals(listOf("pin:user-a", "backup:user-a", "clean", "migrated", "clear"), log)
        assertNull(legacyUserId)
    }

    @Test
    fun `예전 계정 식별자가 없으면 남은 예전 저장소만 지운다`() = runTest {
        val log = mutableListOf<String>()
        val migrator = LegacyDataMigrator(
            readLegacyUserId = { null },
            clearLegacyUserId = { log += "clear" },
            settings = listOf(RecordingSettings("pin", log)),
            cleanLegacyStorage = { log += "clean" },
            onLegacyUserMigrated = { log += "migrated" }
        )

        assertFalse(migrator.run())
        assertEquals(listOf("clean"), log)
    }

    @Test
    fun `설정 이관이 실패하면 식별자를 남겨 다음 실행에서 다시 시도한다`() = runTest {
        var cleared = false
        val migrator = LegacyDataMigrator(
            readLegacyUserId = { "user-a" },
            clearLegacyUserId = { cleared = true },
            settings = listOf(
                object : LegacyUserSettings {
                    override suspend fun adoptLegacyUser(legacyUserId: String) {
                        error("디스크 오류")
                    }
                }
            ),
            cleanLegacyStorage = {},
            onLegacyUserMigrated = {}
        )

        val error = runCatching { migrator.run() }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertFalse(cleared)
    }
}

private class RecordingSettings(private val name: String, private val log: MutableList<String>) :
    LegacyUserSettings {
    override suspend fun adoptLegacyUser(legacyUserId: String) {
        log += "$name:$legacyUserId"
    }
}
