package com.bladderdiary.app.data.repository

import com.bladderdiary.app.data.local.AppDatabase
import com.bladderdiary.app.data.local.RecordEditorPreferenceDataSource
import com.bladderdiary.app.data.local.VoidingEventEntity
import com.bladderdiary.app.domain.model.DEFAULT_URGENCY
import com.bladderdiary.app.domain.model.VoidingEvent
import com.bladderdiary.app.domain.model.VoidingRepository
import com.bladderdiary.app.worker.BackupWorkScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import java.util.UUID

/** 기기 안의 Room DB에만 기록을 저장한다. 기록이 바뀌면 자동 백업을 예약한다. */
class VoidingRepositoryImpl(
    db: AppDatabase,
    private val backupScheduler: BackupWorkScheduler,
    private val recordEditorPreferenceStore: RecordEditorPreferenceDataSource,
    private val clock: () -> Instant = { Clock.System.now() }
) : VoidingRepository {
    private val eventDao = db.voidingEventDao()

    override suspend fun addNow(
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> {
        if (urgency !in 1..5) {
            return Result.failure(IllegalArgumentException("절박감은 1부터 5 사이여야 합니다."))
        }
        return runCatching {
            val now = clock()
            insertEvent(
                epochMs = now.toEpochMilliseconds(),
                localDate = now.toLocalDate(),
                urgency = urgency,
                hasIncontinence = hasIncontinence,
                isNocturia = isNocturia,
                memo = memo,
                volumeMl = volumeMl
            )
        }
    }

    override suspend fun addAt(
        date: LocalDate,
        hour: Int,
        minute: Int,
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> {
        if (hour !in 0..23 || minute !in 0..59) {
            return Result.failure(IllegalArgumentException("시간 형식이 올바르지 않습니다."))
        }
        if (urgency !in 1..5) {
            return Result.failure(IllegalArgumentException("절박감은 1부터 5 사이여야 합니다."))
        }
        return runCatching {
            insertEvent(
                epochMs = date.toEpochMilliseconds(hour = hour, minute = minute),
                localDate = date.toString(),
                urgency = urgency,
                hasIncontinence = hasIncontinence,
                isNocturia = isNocturia,
                memo = memo,
                volumeMl = volumeMl
            )
        }
    }

    override fun observeByDate(date: LocalDate): Flow<List<VoidingEvent>> =
        eventDao.observeByDate(date.toString()).map { list -> list.map { it.toDomain() } }

    override suspend fun getByDateRange(
        startDate: LocalDate,
        endDate: LocalDate
    ): Result<List<VoidingEvent>> {
        if (startDate > endDate) {
            return Result.failure(IllegalArgumentException("기간 범위가 올바르지 않습니다."))
        }
        return runCatching {
            eventDao.getByDateRange(
                startDate = startDate.toString(),
                endDate = endDate.toString()
            ).map { it.toDomain() }
        }
    }

    override fun observeDailyCount(date: LocalDate): Flow<Int> =
        eventDao.observeDailyCount(date.toString())

    override fun observeMonthlyCounts(yearMonth: String): Flow<Map<LocalDate, Int>> =
        eventDao.observeMonthlyCounts("$yearMonth-%")
            .map { dtoList -> dtoList.associate { LocalDate.parse(it.localDate) to it.count } }
            .catch { emit(emptyMap()) }

    override fun observeDefaultUrgency(): Flow<Int> = combine(
        recordEditorPreferenceStore.observeLastUrgency(),
        eventDao.observeLatestUrgency()
    ) { savedUrgency, latestEventUrgency ->
        resolveDefaultUrgency(savedUrgency = savedUrgency, latestEventUrgency = latestEventUrgency)
    }

    override suspend fun delete(localId: String): Result<Unit> {
        val event = eventDao.getById(localId) ?: return Result.failure(
            IllegalStateException("기록을 찾을 수 없습니다.")
        )
        return runCatching {
            // 백업을 병합 복원할 때 지운 기록이 되살아나지 않도록 삭제 표시만 남긴다.
            eventDao.update(
                event.copy(isDeleted = true, updatedAtEpochMs = clock().toEpochMilliseconds())
            )
            backupScheduler.request()
        }
    }

    override suspend fun updateEvent(
        localId: String,
        hour: Int,
        minute: Int,
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> {
        val event = eventDao.getById(localId) ?: return Result.failure(
            IllegalStateException("기록을 찾을 수 없습니다.")
        )
        if (hour !in 0..23 || minute !in 0..59) {
            return Result.failure(IllegalArgumentException("시간 형식이 올바르지 않습니다."))
        }
        if (urgency !in 1..5) {
            return Result.failure(IllegalArgumentException("절박감은 1부터 5 사이여야 합니다."))
        }
        return runCatching {
            val eventDate = LocalDate.parse(event.localDate)
            eventDao.update(
                event.copy(
                    voidedAtEpochMs = eventDate.toEpochMilliseconds(hour = hour, minute = minute),
                    memo = memo,
                    volumeMl = volumeMl.normalizedVolumeMl(),
                    urgency = urgency.normalizedUrgency(),
                    hasIncontinence = hasIncontinence,
                    isNocturia = isNocturia,
                    updatedAtEpochMs = clock().toEpochMilliseconds()
                )
            )
            backupScheduler.request()
        }
    }

    private suspend fun insertEvent(
        epochMs: Long,
        localDate: String,
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ) {
        eventDao.upsert(
            VoidingEventEntity(
                localId = UUID.randomUUID().toString(),
                voidedAtEpochMs = epochMs,
                localDate = localDate,
                isDeleted = false,
                updatedAtEpochMs = clock().toEpochMilliseconds(),
                memo = memo,
                volumeMl = volumeMl.normalizedVolumeMl(),
                urgency = urgency.normalizedUrgency(),
                hasIncontinence = hasIncontinence,
                isNocturia = isNocturia
            )
        )
        runCatching { recordEditorPreferenceStore.saveLastUrgency(urgency) }
        backupScheduler.request()
    }
}

private fun Instant.toLocalDate(): String =
    toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

private fun LocalDate.toEpochMilliseconds(hour: Int, minute: Int): Long =
    LocalDateTime(this, LocalTime(hour = hour, minute = minute))
        .toInstant(TimeZone.currentSystemDefault())
        .toEpochMilliseconds()

private fun Int?.normalizedVolumeMl(): Int? = this?.takeIf { it > 0 }

private fun Int?.normalizedUrgency(): Int? = this?.takeIf { it in 1..5 }

internal fun resolveDefaultUrgency(savedUrgency: Int?, latestEventUrgency: Int?): Int =
    savedUrgency.normalizedUrgency()
        ?: latestEventUrgency.normalizedUrgency()
        ?: DEFAULT_URGENCY
