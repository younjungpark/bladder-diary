package com.bladderdiary.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VoidingEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(event: VoidingEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(events: List<VoidingEventEntity>)

    @Update
    suspend fun update(event: VoidingEventEntity)

    @Query(
        """
        SELECT * FROM voiding_events
        WHERE local_date = :date AND is_deleted = 0
        ORDER BY voided_at_epoch_ms DESC
        """
    )
    fun observeByDate(date: String): Flow<List<VoidingEventEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM voiding_events
        WHERE local_date = :date AND is_deleted = 0
        """
    )
    fun observeDailyCount(date: String): Flow<Int>

    @Query(
        """
        SELECT local_date, COUNT(*) as count FROM voiding_events
        WHERE local_date LIKE :yearMonthPattern AND is_deleted = 0
        GROUP BY local_date
        """
    )
    fun observeMonthlyCounts(yearMonthPattern: String): Flow<List<DailyCountDto>>

    @Query("SELECT * FROM voiding_events WHERE local_id = :localId LIMIT 1")
    suspend fun getById(localId: String): VoidingEventEntity?

    @Query(
        """
        SELECT * FROM voiding_events
        ORDER BY updated_at_epoch_ms ASC, local_id ASC
        """
    )
    suspend fun getAll(): List<VoidingEventEntity>

    @Query("DELETE FROM voiding_events")
    suspend fun deleteAll()

    @Query(
        """
        SELECT * FROM voiding_events
        WHERE local_date BETWEEN :startDate AND :endDate
          AND is_deleted = 0
        ORDER BY local_date ASC, voided_at_epoch_ms ASC
        """
    )
    suspend fun getByDateRange(startDate: String, endDate: String): List<VoidingEventEntity>

    @Query(
        """
        SELECT urgency FROM voiding_events
        WHERE is_deleted = 0
          AND urgency IS NOT NULL
        ORDER BY voided_at_epoch_ms DESC, updated_at_epoch_ms DESC
        LIMIT 1
        """
    )
    fun observeLatestUrgency(): Flow<Int?>
}
