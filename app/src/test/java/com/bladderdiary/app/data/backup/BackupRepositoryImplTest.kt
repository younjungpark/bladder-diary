package com.bladderdiary.app.data.backup

import android.content.Intent
import com.bladderdiary.app.data.drive.DriveAuthorizationClient
import com.bladderdiary.app.data.drive.DriveAuthorizationResult
import com.bladderdiary.app.data.drive.DriveBackupFileClient
import com.bladderdiary.app.data.drive.DriveBackupFileMetadata
import com.bladderdiary.app.domain.model.BackupSettingsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRepositoryImplTest {
    @Test
    fun `자동 백업이 꺼져 있으면 Drive 권한 클라이언트를 만들지 않는다`() = runTest {
        val preferences = FakeBackupPreferenceDataSource(
            BackupSettingsState(isDriveBackupConnected = true, isAutoBackupEnabled = false)
        )
        val driveClient = FakeDriveAuthorizationClient()
        var providerCallCount = 0
        val repository = createRepository(
            preferences = preferences,
            driveAuthorizationClientProvider = {
                providerCallCount += 1
                driveClient
            }
        )

        val result = repository.runAutomaticBackup()

        assertTrue(result.isSuccess)
        assertEquals(0, providerCallCount)
        assertEquals(0, driveClient.authorizeCallCount)
        assertNull(preferences.state.value.lastBackupFailureEpochMs)
    }

    @Test
    fun `자동 백업 권한 확인 실패는 실패 상태만 기록한다`() = runTest {
        val preferences = FakeBackupPreferenceDataSource(
            BackupSettingsState(isDriveBackupConnected = true, isAutoBackupEnabled = true)
        )
        val driveClient = FakeDriveAuthorizationClient(
            authorizationResult = DriveAuthorizationResult.Unavailable("Google Play 확인 필요")
        )
        var providerCallCount = 0
        val repository = createRepository(
            preferences = preferences,
            driveAuthorizationClientProvider = {
                providerCallCount += 1
                driveClient
            }
        )

        val result = repository.runAutomaticBackup()

        assertTrue(result.exceptionOrNull() is BackupPermissionException)
        assertEquals(1, providerCallCount)
        assertEquals(1, driveClient.authorizeCallCount)
        assertEquals("Google Play 확인 필요", preferences.state.value.lastBackupErrorMessage)
        assertEquals(1_000L, preferences.state.value.lastBackupFailureEpochMs)
    }

    private fun createRepository(
        preferences: FakeBackupPreferenceDataSource,
        driveAuthorizationClientProvider: () -> DriveAuthorizationClient
    ): BackupRepositoryImpl = BackupRepositoryImpl(
        backupEngine = BackupEngine(
            localDataSource = FakeRepositoryBackupLocalDataSource(),
            backupDekStore = FakeBackupDekStore(),
            driveBackupFileClient = FakeRepositoryDriveBackupFileClient()
        ),
        preferenceStore = preferences,
        scheduler = FakeBackupWorkScheduler(),
        driveAuthorizationClientProvider = driveAuthorizationClientProvider,
        clock = { 1_000L },
        logInfo = {},
        logWarning = { _, _ -> }
    )
}

private class FakeBackupPreferenceDataSource(initialState: BackupSettingsState) :
    BackupPreferenceDataSource {
    val state = MutableStateFlow(initialState)

    override fun observe(): Flow<BackupSettingsState> = state

    override suspend fun read(): BackupSettingsState = state.value

    override suspend fun setAutoBackupEnabled(isEnabled: Boolean) {
        state.value = state.value.copy(isAutoBackupEnabled = isEnabled)
    }

    override suspend fun markBackupSuccess(completedAtEpochMs: Long) {
        state.value = state.value.copy(
            isDriveBackupConnected = true,
            lastBackupSuccessEpochMs = completedAtEpochMs,
            lastBackupFailureEpochMs = null,
            lastBackupErrorMessage = null
        )
    }

    override suspend fun markBackupFailure(failedAtEpochMs: Long, message: String?) {
        state.value = state.value.copy(
            lastBackupFailureEpochMs = failedAtEpochMs,
            lastBackupErrorMessage = message
        )
    }

    override suspend fun clear() {
        state.value = BackupSettingsState()
    }
}

private class FakeBackupWorkScheduler : com.bladderdiary.app.worker.BackupWorkScheduler {
    override fun request() = Unit

    override fun cancel() = Unit
}

private class FakeDriveAuthorizationClient(
    private val authorizationResult: DriveAuthorizationResult =
        DriveAuthorizationResult.Unavailable("not configured")
) : DriveAuthorizationClient {
    var authorizeCallCount = 0

    override suspend fun authorizeDriveAppData(): DriveAuthorizationResult {
        authorizeCallCount += 1
        return authorizationResult
    }

    override fun parseAuthorizationResult(data: Intent?): DriveAuthorizationResult =
        authorizationResult

    override suspend fun clearCachedToken() = Unit

    override suspend fun revokeDriveAccess(): Result<Unit> = Result.success(Unit)
}

private class FakeRepositoryBackupLocalDataSource : BackupLocalDataSource {
    override suspend fun exportPayload(): BackupPlainPayloadV2 = BackupPlainPayloadV2(
        exportedAtEpochMs = 1_000L,
        sourceAppVersionName = "1.1.0",
        sourceAppVersionCode = 24,
        sourceDatabaseVersion = 9,
        records = emptyList()
    )

    override suspend fun restorePayload(
        payload: BackupPlainPayloadV2,
        mode: BackupRestoreMode
    ): BackupRestoreReport = BackupRestoreReport(
        mode = mode,
        restoredCount = 0,
        replacedExistingCount = 0,
        keptLocalNewerCount = 0,
        deletedExistingCount = 0
    )
}

private class FakeRepositoryDriveBackupFileClient : DriveBackupFileClient {
    override suspend fun uploadLatestBackup(
        accessToken: String,
        backupJson: String
    ): DriveBackupFileMetadata = DriveBackupFileMetadata(
        fileId = "backup-file",
        fileName = BACKUP_FILE_NAME,
        modifiedTime = "2026-05-23T00:00:00Z"
    )

    override suspend fun downloadLatestBackup(accessToken: String): String =
        throw BackupNotFoundException()
}
