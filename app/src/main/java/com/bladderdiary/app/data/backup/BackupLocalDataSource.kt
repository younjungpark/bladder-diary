package com.bladderdiary.app.data.backup

interface BackupLocalDataSource {
    suspend fun exportPayload(): BackupPlainPayloadV2

    suspend fun restorePayload(
        payload: BackupPlainPayloadV2,
        mode: BackupRestoreMode
    ): BackupRestoreReport
}
