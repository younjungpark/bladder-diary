package com.bladderdiary.app.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 1.0.8 DB(버전 8)를 계정 없는 DB(버전 9)로 옮기는 마이그레이션을 실제 SQLite로 확인한다. */
@RunWith(AndroidJUnit4::class)
class LegacyAccountMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "legacy-account-migration-test.db"

    @Before
    fun setUp() {
        context.deleteDatabase(databaseName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun 계정이_하나면_그_계정의_기록과_삭제_표시를_그대로_남긴다() = runBlocking {
        createV8Database {
            insertEvent("e1", "user-a", updatedAt = 100L, memo = "메모", volumeMl = 250)
            insertEvent("e2", "user-a", updatedAt = 200L, isDeleted = true)
            insertSyncQueue("q1", "e1")
        }

        val db = openMigrated(sessionUserId = null)
        val events = db.voidingEventDao().getAll().sortedBy { it.localId }

        assertEquals(listOf("e1", "e2"), events.map { it.localId })
        assertEquals("메모", events[0].memo)
        assertEquals(250, events[0].volumeMl)
        assertEquals(4, events[0].urgency)
        assertTrue(events[0].hasIncontinence)
        assertTrue(events[1].isDeleted)
        assertEquals(200L, events[1].updatedAtEpochMs)
        assertEquals("user-a", db.legacyMigrationDao().getLegacyUserId())
        assertFalse(db.hasTable("sync_queue"))
        db.close()
    }

    @Test
    fun 계정이_여럿이면_세션_계정의_기록만_남긴다() = runBlocking {
        createV8Database {
            insertEvent("a1", "user-a", updatedAt = 900L)
            insertEvent("b1", "user-b", updatedAt = 100L)
        }

        val db = openMigrated(sessionUserId = "user-b")

        assertEquals(listOf("b1"), db.voidingEventDao().getAll().map { it.localId })
        assertEquals("user-b", db.legacyMigrationDao().getLegacyUserId())
        db.close()
    }

    @Test
    fun 계정이_여럿이고_세션이_없으면_가장_최근에_고친_계정을_남긴다() = runBlocking {
        createV8Database {
            insertEvent("a1", "user-a", updatedAt = 100L)
            insertEvent("b1", "user-b", updatedAt = 900L)
            insertEvent("b2", "user-b", updatedAt = 300L)
        }

        val db = openMigrated(sessionUserId = null)

        assertEquals(setOf("b1", "b2"), db.voidingEventDao().getAll().map { it.localId }.toSet())
        assertEquals("user-b", db.legacyMigrationDao().getLegacyUserId())
        db.close()
    }

    @Test
    fun 기록이_없으면_예전_계정_식별자를_남기지_않는다() = runBlocking {
        createV8Database {}

        val db = openMigrated(sessionUserId = null)

        assertTrue(db.voidingEventDao().getAll().isEmpty())
        assertNull(db.legacyMigrationDao().getLegacyUserId())
        db.close()
    }

    private fun openMigrated(sessionUserId: String?): AppDatabase = Room.databaseBuilder(
        context,
        AppDatabase::class.java,
        databaseName
    )
        .addMigrations(LegacyAccountMigration { sessionUserId })
        .build()
        .also { it.openHelper.writableDatabase }

    private fun createV8Database(block: SQLiteDatabase.() -> Unit) {
        val file = context.getDatabasePath(databaseName)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `voiding_events` (" +
                    "`local_id` TEXT NOT NULL, `user_id` TEXT NOT NULL, " +
                    "`voided_at_epoch_ms` INTEGER NOT NULL, `local_date` TEXT NOT NULL, " +
                    "`is_deleted` INTEGER NOT NULL, `sync_state` TEXT NOT NULL, " +
                    "`updated_at_epoch_ms` INTEGER NOT NULL, `memo` TEXT, `volume_ml` INTEGER, " +
                    "`urgency` INTEGER, `has_incontinence` INTEGER NOT NULL, " +
                    "`is_nocturia` INTEGER NOT NULL, `memo_ciphertext` TEXT, " +
                    "`memo_encryption` TEXT NOT NULL, `record_ciphertext` TEXT, " +
                    "`record_encryption` TEXT NOT NULL, PRIMARY KEY(`local_id`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `sync_queue` (" +
                    "`queue_id` TEXT NOT NULL, `event_local_id` TEXT NOT NULL, " +
                    "`action` TEXT NOT NULL, `retry_count` INTEGER NOT NULL, " +
                    "`last_error` TEXT, PRIMARY KEY(`queue_id`))"
            )
            db.block()
            db.version = 8
        }
    }

    private fun SQLiteDatabase.insertEvent(
        localId: String,
        userId: String,
        updatedAt: Long,
        isDeleted: Boolean = false,
        memo: String? = null,
        volumeMl: Int? = null
    ) {
        insertOrThrow(
            "voiding_events",
            null,
            ContentValues().apply {
                put("local_id", localId)
                put("user_id", userId)
                put("voided_at_epoch_ms", updatedAt - 10)
                put("local_date", "2026-04-20")
                put("is_deleted", if (isDeleted) 1 else 0)
                put("sync_state", "SYNCED")
                put("updated_at_epoch_ms", updatedAt)
                put("memo", memo)
                put("volume_ml", volumeMl)
                put("urgency", 4)
                put("has_incontinence", 1)
                put("is_nocturia", 0)
                put("memo_ciphertext", memo)
                put("memo_encryption", "NONE")
                put("record_encryption", "NONE")
            }
        )
    }

    private fun SQLiteDatabase.insertSyncQueue(queueId: String, eventLocalId: String) {
        insertOrThrow(
            "sync_queue",
            null,
            ContentValues().apply {
                put("queue_id", queueId)
                put("event_local_id", eventLocalId)
                put("action", "UPSERT")
                put("retry_count", 0)
            }
        )
    }

    private fun AppDatabase.hasTable(name: String): Boolean =
        openHelper.readableDatabase
            .query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name))
            .use { it.count > 0 }
}
