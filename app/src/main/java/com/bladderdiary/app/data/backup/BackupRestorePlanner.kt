package com.bladderdiary.app.data.backup

import com.bladderdiary.app.data.local.VoidingEventEntity

internal data class BackupRestorePlan(
    val recordsToUpsert: List<VoidingEventEntity>,
    val deleteExistingEvents: Boolean,
    val report: BackupRestoreReport
)

internal object BackupRestorePlanner {
    fun plan(
        localRecords: List<VoidingEventEntity>,
        backupRecords: List<BackupRecordV1>,
        mode: BackupRestoreMode
    ): BackupRestorePlan {
        val latestBackupRecords = backupRecords
            .groupBy { it.localId }
            .values
            .map { records -> records.maxBy { it.updatedAtEpochMs } }
        return when (mode) {
            BackupRestoreMode.MERGE -> planMerge(
                localById = localRecords.associateBy { it.localId },
                backupRecords = latestBackupRecords
            )

            BackupRestoreMode.REPLACE -> planReplace(
                localRecords = localRecords,
                backupRecords = latestBackupRecords
            )
        }
    }

    private fun planMerge(
        localById: Map<String, VoidingEventEntity>,
        backupRecords: List<BackupRecordV1>
    ): BackupRestorePlan {
        var replacedExistingCount = 0
        var keptLocalNewerCount = 0
        val recordsToUpsert = backupRecords.mapNotNull { backupRecord ->
            val local = localById[backupRecord.localId]
            if (local != null && local.updatedAtEpochMs > backupRecord.updatedAtEpochMs) {
                keptLocalNewerCount++
                return@mapNotNull null
            }
            if (local != null) {
                replacedExistingCount++
            }
            backupRecord.toEntity()
        }
        return BackupRestorePlan(
            recordsToUpsert = recordsToUpsert,
            deleteExistingEvents = false,
            report = BackupRestoreReport(
                mode = BackupRestoreMode.MERGE,
                restoredCount = recordsToUpsert.size,
                replacedExistingCount = replacedExistingCount,
                keptLocalNewerCount = keptLocalNewerCount,
                deletedExistingCount = 0
            )
        )
    }

    private fun planReplace(
        localRecords: List<VoidingEventEntity>,
        backupRecords: List<BackupRecordV1>
    ): BackupRestorePlan {
        val recordsToUpsert = backupRecords.map { it.toEntity() }
        val restoredIds = recordsToUpsert.map { it.localId }.toSet()
        return BackupRestorePlan(
            recordsToUpsert = recordsToUpsert,
            deleteExistingEvents = true,
            report = BackupRestoreReport(
                mode = BackupRestoreMode.REPLACE,
                restoredCount = recordsToUpsert.size,
                replacedExistingCount = localRecords.count { it.localId in restoredIds },
                keptLocalNewerCount = 0,
                deletedExistingCount = localRecords.count { it.localId !in restoredIds }
            )
        )
    }

    private fun BackupRecordV1.toEntity(): VoidingEventEntity = VoidingEventEntity(
        localId = localId,
        voidedAtEpochMs = voidedAtEpochMs,
        localDate = localDate,
        isDeleted = isDeleted,
        updatedAtEpochMs = updatedAtEpochMs,
        memo = memo,
        volumeMl = volumeMl,
        urgency = urgency,
        hasIncontinence = hasIncontinence,
        isNocturia = isNocturia
    )
}
