package com.bladderdiary.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 계정이 있던 DB(8)를 계정 없는 로컬 전용 DB(9)로 바꾼다.
 *
 * 남길 예전 계정 하나([selectLegacyUserId])의 기록만 새 테이블로 옮기고, 나머지 계정의 기록과
 * 동기화 큐를 지운다. 고른 계정 식별자는 설정 이관을 위해 `legacy_migration` 테이블에 남긴다.
 *
 * @param sessionUserIdProvider 세션 저장소에 남은 마지막 계정 식별자를 읽는다. Room이 DB를 여는
 * 백그라운드 스레드에서 호출한다.
 */
class LegacyAccountMigration(private val sessionUserIdProvider: () -> String?) : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val targetUserId = selectLegacyUserId(
            sessionUserId = sessionUserIdProvider(),
            candidates = readCandidates(db)
        )
        db.execSQL(CREATE_VOIDING_EVENTS_V9.replace("`voiding_events`", "`voiding_events_v9`"))
        if (targetUserId != null) {
            db.execSQL(
                """
                INSERT INTO voiding_events_v9 (
                    local_id, voided_at_epoch_ms, local_date, is_deleted, updated_at_epoch_ms,
                    memo, volume_ml, urgency, has_incontinence, is_nocturia
                )
                SELECT
                    local_id, voided_at_epoch_ms, local_date, is_deleted, updated_at_epoch_ms,
                    memo, volume_ml, urgency, has_incontinence, is_nocturia
                FROM voiding_events
                WHERE user_id = ?
                """.trimIndent(),
                arrayOf<Any>(targetUserId)
            )
        }
        db.execSQL("DROP TABLE voiding_events")
        db.execSQL("ALTER TABLE voiding_events_v9 RENAME TO voiding_events")
        db.execSQL("DROP TABLE IF EXISTS sync_queue")
        db.execSQL(CREATE_LEGACY_MIGRATION_V9)
        if (targetUserId != null) {
            db.execSQL(
                "INSERT INTO legacy_migration (id, legacy_user_id) VALUES (?, ?)",
                arrayOf<Any>(LegacyMigrationEntity.SINGLE_ROW_ID, targetUserId)
            )
        }
    }

    private fun readCandidates(db: SupportSQLiteDatabase): List<LegacyUserCandidate> = db.query(
        "SELECT user_id, MAX(updated_at_epoch_ms) FROM voiding_events GROUP BY user_id"
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    LegacyUserCandidate(
                        userId = cursor.getString(0),
                        latestUpdatedAtEpochMs = cursor.getLong(1)
                    )
                )
            }
        }
    }

    private companion object {
        private const val CREATE_VOIDING_EVENTS_V9 =
            "CREATE TABLE IF NOT EXISTS `voiding_events` (" +
                "`local_id` TEXT NOT NULL, " +
                "`voided_at_epoch_ms` INTEGER NOT NULL, " +
                "`local_date` TEXT NOT NULL, " +
                "`is_deleted` INTEGER NOT NULL, " +
                "`updated_at_epoch_ms` INTEGER NOT NULL, " +
                "`memo` TEXT, " +
                "`volume_ml` INTEGER, " +
                "`urgency` INTEGER, " +
                "`has_incontinence` INTEGER NOT NULL, " +
                "`is_nocturia` INTEGER NOT NULL, " +
                "PRIMARY KEY(`local_id`))"
        private const val CREATE_LEGACY_MIGRATION_V9 =
            "CREATE TABLE IF NOT EXISTS `legacy_migration` (" +
                "`id` INTEGER NOT NULL, " +
                "`legacy_user_id` TEXT NOT NULL, " +
                "PRIMARY KEY(`id`))"
    }
}
