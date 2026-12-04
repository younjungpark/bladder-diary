package com.bladderdiary.app.data.backup

import androidx.room.withTransaction
import com.bladderdiary.app.data.local.AppDatabase
import kotlinx.datetime.Clock

class RoomBackupLocalDataSource(
    private val db: AppDatabase,
    private val metadataProvider: BackupAppMetadataProvider = DefaultBackupAppMetadataProvider(),
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() }
) : BackupLocalDataSource {
    private val eventDao = db.voidingEventDao()

    override suspend fun exportPayload(): BackupPlainPayloadV2 {
        val metadata = metadataProvider.current()
        val records = eventDao.getAll().map { entity ->
            BackupRecordV1(
                localId = entity.localId,
                voidedAtEpochMs = entity.voidedAtEpochMs,
                localDate = entity.localDate,
                isDeleted = entity.isDeleted,
                updatedAtEpochMs = entity.updatedAtEpochMs,
                memo = entity.memo,
                volumeMl = entity.volumeMl,
                urgency = entity.urgency,
                hasIncontinence = entity.hasIncontinence,
                isNocturia = entity.isNocturia
            )
        }
        return BackupPlainPayloadV2(
            exportedAtEpochMs = clock(),
            sourceAppVersionName = metadata.versionName,
            sourceAppVersionCode = metadata.versionCode,
            sourceDatabaseVersion = metadata.databaseVersion,
            records = records
        )
    }

    override suspend fun restorePayload(
        payload: BackupPlainPayloadV2,
        mode: BackupRestoreMode
    ): BackupRestoreReport {
        BackupPayloadValidator.validate(payload)
        val plan = BackupRestorePlanner.plan(
            localRecords = eventDao.getAll(),
            backupRecords = payload.records,
            mode = mode
        )
        db.withTransaction {
            if (plan.deleteExistingEvents) {
                eventDao.deleteAll()
            }
            if (plan.recordsToUpsert.isNotEmpty()) {
                eventDao.upsertAll(plan.recordsToUpsert)
            }
        }
        return plan.report
    }
}
