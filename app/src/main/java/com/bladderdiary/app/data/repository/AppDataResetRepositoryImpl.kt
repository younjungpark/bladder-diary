package com.bladderdiary.app.data.repository

import com.bladderdiary.app.data.backup.BackupDekStore
import com.bladderdiary.app.data.backup.BackupPreferenceDataSource
import com.bladderdiary.app.data.drive.DriveAuthorizationClient
import com.bladderdiary.app.data.local.AppDatabase
import com.bladderdiary.app.data.local.AppNoticeStore
import com.bladderdiary.app.data.local.PinStoreDataSource
import com.bladderdiary.app.data.local.RecordEditorPreferenceDataSource
import com.bladderdiary.app.domain.model.AppDataResetRepository
import com.bladderdiary.app.domain.model.LockRepository
import com.bladderdiary.app.worker.BackupWorkScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppDataResetRepositoryImpl(
    private val db: AppDatabase,
    private val pinStore: PinStoreDataSource,
    private val lockRepository: LockRepository,
    private val backupDekStore: BackupDekStore,
    private val backupPreferenceStore: BackupPreferenceDataSource,
    private val recordEditorPreferenceStore: RecordEditorPreferenceDataSource,
    private val appNoticeStore: AppNoticeStore,
    private val backupScheduler: BackupWorkScheduler,
    private val driveAuthorizationClientProvider: () -> DriveAuthorizationClient
) : AppDataResetRepository {
    override suspend fun resetAppData(): Result<Unit> = runCatching {
        backupScheduler.cancel()
        // 권한 해제가 실패해도 기기 안의 데이터는 지운다. 사용자는 Google 계정 설정에서 직접 해제할 수 있다.
        driveAuthorizationClientProvider().revokeDriveAccess()
        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }
        pinStore.clear()
        // 1.0.x 백업(v1)을 풀 때 쓰는 예전 백업 키 식별자는 남긴다. PIN 분실로 초기화한 뒤에도
        // 이 기기에서 만든 v1 백업 파일을 복원할 수 있어야 한다. 기록 내용은 담지 않는 값이다.
        val legacyBackupKeyId = backupDekStore.loadLegacyBackupKeyId()
        backupDekStore.clear()
        legacyBackupKeyId?.let { backupDekStore.saveLegacyBackupKeyId(it) }
        backupPreferenceStore.clear()
        recordEditorPreferenceStore.clear()
        appNoticeStore.clear()
        lockRepository.clearRuntimeUnlock()
    }
}
