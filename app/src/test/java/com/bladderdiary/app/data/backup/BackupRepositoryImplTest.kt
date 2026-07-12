package com.bladderdiary.app.data.backup

import android.content.Intent
import com.bladderdiary.app.data.drive.DriveAuthorizationClient
import com.bladderdiary.app.data.drive.DriveAuthorizationResult
import com.bladderdiary.app.data.drive.DriveBackupFileClient
import com.bladderdiary.app.data.drive.DriveBackupFileMetadata
import com.bladderdiary.app.domain.model.AuthAccount
import com.bladderdiary.app.domain.model.AuthRepository
import com.bladderdiary.app.domain.model.AuthResult
import com.bladderdiary.app.domain.model.BackupSettingsState
import com.bladderdiary.app.domain.model.SocialProvider
import com.bladderdiary.app.domain.model.UserSession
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
        authRepository = FakeAuthRepository(),
        backupEngine = BackupEngine(
            localDataSource = FakeRepositoryBackupLocalDataSource(),
            backupDekStore = FakeRepositoryBackupDekStore(),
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

private class FakeAuthRepository : AuthRepository {
    private val sessionState = MutableStateFlow<UserSession?>(
        UserSession(userId = "user-1", accessToken = "access", refreshToken = "refresh")
    )

    override val sessionFlow: Flow<UserSession?> = sessionState
    override val rememberedAccountFlow: Flow<AuthAccount?> =
        MutableStateFlow(AuthAccount(userId = "user-1"))
    override val accountSwitchArmedFlow: Flow<Boolean> = MutableStateFlow(false)

    override suspend fun signUp(
        email: String,
        password: String
    ): Result<com.bladderdiary.app.domain.model.SignUpResult> =
        Result.success(com.bladderdiary.app.domain.model.SignUpResult("user-1", false))

    override suspend fun signIn(email: String, password: String): Result<AuthResult> =
        Result.success(AuthResult(userId = "user-1"))

    override suspend fun signInWithSocial(provider: SocialProvider): Result<Unit> =
        Result.success(Unit)

    override suspend fun handleOAuthCallback(callbackUrl: String): Result<AuthResult> =
        Result.success(AuthResult(userId = "user-1"))

    override suspend fun armAccountSwitch() = Unit

    override suspend fun clearPendingAccountSwitch() = Unit

    override suspend fun signOut() {
        sessionState.value = null
    }

    override suspend fun getSession(): UserSession? = sessionState.value

    override suspend fun refreshSession(staleAccessToken: String?): Result<UserSession> =
        sessionState.value?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException("로그인이 필요합니다."))
}

private class FakeBackupPreferenceDataSource(initialState: BackupSettingsState) :
    BackupPreferenceDataSource {
    val state = MutableStateFlow(initialState)

    override fun observe(userId: String): Flow<BackupSettingsState> = state

    override suspend fun read(userId: String): BackupSettingsState = state.value

    override suspend fun setAutoBackupEnabled(userId: String, isEnabled: Boolean) {
        state.value = state.value.copy(isAutoBackupEnabled = isEnabled)
    }

    override suspend fun markBackupSuccess(userId: String, completedAtEpochMs: Long) {
        state.value = state.value.copy(
            isDriveBackupConnected = true,
            lastBackupSuccessEpochMs = completedAtEpochMs,
            lastBackupFailureEpochMs = null,
            lastBackupErrorMessage = null
        )
    }

    override suspend fun markBackupFailure(
        userId: String,
        failedAtEpochMs: Long,
        message: String?
    ) {
        state.value = state.value.copy(
            lastBackupFailureEpochMs = failedAtEpochMs,
            lastBackupErrorMessage = message
        )
    }

    override suspend fun clearUser(userId: String) {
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
}

private class FakeRepositoryBackupLocalDataSource : BackupLocalDataSource {
    override suspend fun exportPayload(userId: String): BackupPlainPayloadV1 = BackupPlainPayloadV1(
        exportedAtEpochMs = 1_000L,
        sourceAppVersionName = "1.0.5",
        sourceAppVersionCode = 16,
        sourceDatabaseVersion = 1,
        userId = userId,
        records = emptyList()
    )

    override suspend fun restorePayload(
        userId: String,
        payload: BackupPlainPayloadV1,
        mode: BackupRestoreMode
    ): BackupRestoreReport = BackupRestoreReport(
        mode = mode,
        restoredCount = 0,
        replacedExistingCount = 0,
        keptLocalNewerCount = 0,
        deletedExistingCount = 0
    )
}

private class FakeRepositoryBackupDekStore : BackupDekStore {
    override suspend fun save(userId: String, storedBackupDek: StoredBackupDek) = Unit

    override suspend fun load(userId: String): StoredBackupDek? = null

    override suspend fun clear(userId: String) = Unit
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
