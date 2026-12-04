package com.bladderdiary.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * 1.0.x에서 업데이트할 때 남긴 기록을 소유했던 예전 계정 식별자다.
 *
 * Room 마이그레이션이 기록과 같은 트랜잭션에서 저장하고, 설정 이관이 끝나면 지운다.
 * 설정 이관이 중간에 실패해도 다음 실행 때 이 값으로 다시 시도할 수 있다.
 */
@Entity(tableName = "legacy_migration")
data class LegacyMigrationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Int = SINGLE_ROW_ID,
    @ColumnInfo(name = "legacy_user_id")
    val legacyUserId: String
) {
    companion object {
        const val SINGLE_ROW_ID = 1
    }
}

@Dao
interface LegacyMigrationDao {
    @Query("SELECT legacy_user_id FROM legacy_migration WHERE id = 1 LIMIT 1")
    suspend fun getLegacyUserId(): String?

    @Query("DELETE FROM legacy_migration")
    suspend fun clear()
}
