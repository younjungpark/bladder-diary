package com.bladderdiary.app.data.backup

import android.util.Log
import com.bladderdiary.app.data.drive.DriveAuthorizationClient
import com.bladderdiary.app.data.drive.DriveAuthorizationResult
import com.bladderdiary.app.domain.model.AuthRepository
import com.bladderdiary.app.domain.model.BackupRepository
import com.bladderdiary.app.domain.model.BackupRestorePreview
import com.bladderdiary.app.domain.model.BackupSettingsState
import com.bladderdiary.app.worker.BackupWorkScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class BackupRepositoryImpl(
    private val authRepository: AuthRepository,
    private val backupEngine: BackupEngine,
    private val preferenceStore: BackupPreferenceDataSource,
    private val scheduler: BackupWorkScheduler,
    private val driveAuthorizationClientProvider: () -> DriveAuthorizationClient,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val logInfo: (String) -> Unit = { message -> Log.i(TAG, message) },
    private val logWarning: (String, Throwable?) -> Unit = { message, error ->
        if (error == null) {
            Log.w(TAG, message)
        } else {
            Log.w(TAG, message, error)
        }
    }
) : BackupRepository {
    private val activeBackupCount = MutableStateFlow(0)
    private val restoreMutex = Mutex()
    private val passwordChangeMutex = Mutex()
    private var pendingRestore: PendingRestore? = null
    private var pendingPasswordChange: PendingPasswordChange? = null

    override fun observeState(): Flow<BackupSettingsState> =
        authRepository.sessionFlow.flatMapLatest { session ->
            if (session == null) {
                flowOf(BackupSettingsState())
            } else {
                combine(
                    preferenceStore.observe(session.userId),
                    activeBackupCount.map { it > 0 }
                ) { storedState, isRunning ->
                    storedState.copy(isBackupRunning = isRunning)
                }
            }
        }

    override suspend fun backupToDrive(accessToken: String, passphrase: CharArray): Result<Unit> =
        withBackupInProgress {
            val userId = currentUserId()
            val result = backupEngine.uploadLatestBackup(
                accessToken = accessToken,
                userId = userId,
                passphrase = passphrase
            ).map { Unit }
            recordBackupResult(userId, result)
            result
        }

    override suspend fun backupToDriveWithStoredKey(accessToken: String): Result<Unit> =
        withBackupInProgress {
            val userId = currentUserId()
            val result = backupEngine.uploadLatestBackupWithStoredKey(
                accessToken = accessToken,
                userId = userId
            ).map { Unit }
            recordBackupResult(userId, result)
            result
        }

    override suspend fun createManualBackup(passphrase: CharArray): Result<String> =
        withBackupInProgress {
            val userId = currentUserId()
            backupEngine.createBackupEnvelope(
                userId = userId,
                passphrase = passphrase
            )
        }

    override suspend fun createManualBackupWithStoredKey(): Result<String> = withBackupInProgress {
        val userId = currentUserId()
        backupEngine.createBackupEnvelopeWithStoredKey(userId)
    }

    override suspend fun prepareDriveRestore(
        accessToken: String,
        passphrase: CharArray
    ): Result<BackupRestorePreview> = withBackupInProgress {
        val userId = currentUserId()
        backupEngine.downloadAndDecryptLatestBackup(
            accessToken = accessToken,
            userId = userId,
            passphrase = passphrase
        ).mapCatching { decryption ->
            cachePendingRestore(userId, decryption)
        }
    }

    override suspend fun prepareManualRestore(
        envelopeJson: String,
        passphrase: CharArray
    ): Result<BackupRestorePreview> = withBackupInProgress {
        val userId = currentUserId()
        backupEngine.decryptEnvelope(
            userId = userId,
            envelopeJson = envelopeJson,
            passphrase = passphrase
        ).mapCatching { decryption ->
            cachePendingRestore(userId, decryption)
        }
    }

    override suspend fun prepareDriveBackupPasswordChange(
        accessToken: String,
        currentPassphrase: CharArray
    ): Result<BackupRestorePreview> = withBackupInProgress {
        val userId = currentUserId()
        backupEngine.downloadAndDecryptLatestBackup(
            accessToken = accessToken,
            userId = userId,
            passphrase = currentPassphrase
        ).mapCatching { decryption ->
            cachePendingPasswordChange(
                accessToken = accessToken,
                userId = userId,
                decryption = decryption
            )
        }
    }

    override suspend fun confirmDriveBackupPasswordChange(newPassphrase: CharArray): Result<Unit> =
        withBackupInProgress {
            val activeUserId = currentUserId()
            val passwordChange = passwordChangeMutex.withLock {
                pendingPasswordChange ?: throw IllegalStateException(
                    "비밀번호를 변경할 백업 확인 정보가 없습니다."
                )
            }
            if (passwordChange.userId != activeUserId) {
                passwordChangeMutex.withLock {
                    pendingPasswordChange = null
                }
                return@withBackupInProgress Result.failure(
                    IllegalStateException("로그인 사용자가 변경되었습니다. 다시 시도해 주세요.")
                )
            }

            val result = backupEngine.uploadReEncryptedBackup(
                accessToken = passwordChange.accessToken,
                userId = passwordChange.userId,
                decryption = passwordChange.decryption,
                newPassphrase = newPassphrase
            ).map { Unit }
            recordBackupResult(passwordChange.userId, result)
            if (result.isSuccess) {
                passwordChangeMutex.withLock {
                    if (
                        pendingPasswordChange?.preview?.previewId ==
                        passwordChange.preview.previewId
                    ) {
                        pendingPasswordChange = null
                    }
                }
            }
            result
        }

    override suspend fun cancelPendingBackupPasswordChange() {
        passwordChangeMutex.withLock {
            pendingPasswordChange = null
        }
    }

    override suspend fun confirmPendingRestore(
        mode: BackupRestoreMode
    ): Result<BackupRestoreReport> = withBackupInProgress {
        val restore = restoreMutex.withLock {
            pendingRestore ?: throw IllegalStateException("복원할 백업 미리보기가 없습니다.")
        }
        val result = backupEngine.restoreDecrypted(
            userId = restore.userId,
            decryption = restore.decryption,
            mode = mode
        )
        if (result.isSuccess) {
            restoreMutex.withLock {
                if (pendingRestore?.preview?.previewId == restore.preview.previewId) {
                    pendingRestore = null
                }
            }
        }
        result
    }

    override suspend fun cancelPendingRestore() {
        restoreMutex.withLock {
            pendingRestore = null
        }
    }

    override suspend fun setAutoBackupEnabled(isEnabled: Boolean): Result<Unit> = runCatching {
        val userId = currentUserId()
        if (isEnabled) {
            val state = preferenceStore.read(userId)
            if (!state.isDriveBackupConnected) {
                throw BackupPermissionException("먼저 백업 비밀번호로 Google Drive 백업을 한 번 만들어주세요.")
            }
            preferenceStore.setAutoBackupEnabled(userId, true)
            scheduler.request()
        } else {
            preferenceStore.setAutoBackupEnabled(userId, false)
            scheduler.cancel()
        }
    }

    override suspend fun runAutomaticBackup(): Result<Unit> = withBackupInProgress {
        val session =
            authRepository.getSession() ?: return@withBackupInProgress Result.success(Unit).also {
                logInfo("Automatic backup skipped: no active session")
            }
        val settings = preferenceStore.read(session.userId)
        if (!settings.isAutoBackupEnabled) {
            return@withBackupInProgress Result.success(Unit).also {
                logInfo("Automatic backup skipped: disabled")
            }
        }
        logInfo("Automatic backup requesting Drive authorization")
        val authResult = driveAuthorizationClientProvider().authorizeDriveAppData()
        val accessToken = when (authResult) {
            is DriveAuthorizationResult.Authorized -> authResult.token.accessToken

            is DriveAuthorizationResult.RequiresUserResolution -> {
                logWarning("Automatic backup requires user Drive authorization resolution", null)
                return@withBackupInProgress recordAutomaticFailure(
                    userId = session.userId,
                    error = BackupPermissionException("Google Drive 권한을 다시 확인해 주세요.")
                )
            }

            DriveAuthorizationResult.Denied -> {
                logWarning("Automatic backup Drive authorization denied", null)
                return@withBackupInProgress recordAutomaticFailure(
                    userId = session.userId,
                    error = BackupPermissionException("Google Drive 권한이 거부되었습니다.")
                )
            }

            is DriveAuthorizationResult.Unavailable -> {
                logWarning(
                    "Automatic backup Drive authorization unavailable: ${authResult.reason}",
                    null
                )
                return@withBackupInProgress recordAutomaticFailure(
                    userId = session.userId,
                    error = BackupPermissionException(authResult.reason)
                )
            }
        }
        val result = backupEngine.uploadLatestBackupWithStoredKey(
            accessToken = accessToken,
            userId = session.userId
        ).map { Unit }
        recordBackupResult(session.userId, result)
        logInfo("Automatic backup finished success=${result.isSuccess}")
        result
    }

    private suspend fun currentUserId(): String =
        authRepository.getSession()?.userId ?: throw IllegalStateException("로그인이 필요합니다.")

    private suspend fun cachePendingRestore(
        userId: String,
        decryption: BackupEnvelopeDecryption
    ): BackupRestorePreview {
        val preview = decryption.toPreview()
        restoreMutex.withLock {
            pendingRestore = PendingRestore(
                userId = userId,
                preview = preview,
                decryption = decryption
            )
        }
        return preview
    }

    private suspend fun cachePendingPasswordChange(
        accessToken: String,
        userId: String,
        decryption: BackupEnvelopeDecryption
    ): BackupRestorePreview {
        val preview = decryption.toPreview()
        passwordChangeMutex.withLock {
            pendingPasswordChange = PendingPasswordChange(
                accessToken = accessToken,
                userId = userId,
                preview = preview,
                decryption = decryption
            )
        }
        return preview
    }

    private fun BackupEnvelopeDecryption.toPreview(): BackupRestorePreview = BackupRestorePreview(
        previewId = UUID.randomUUID().toString(),
        createdAtEpochMs = createdAtEpochMs,
        sourceAppVersionName = appVersionName,
        sourceAppVersionCode = appVersionCode,
        sourceDatabaseVersion = databaseVersion,
        recordCount = payload.records.size,
        deletedRecordCount = payload.records.count { it.isDeleted }
    )

    private suspend fun recordBackupResult(userId: String, result: Result<Unit>) {
        if (result.isSuccess) {
            preferenceStore.markBackupSuccess(userId, clock())
        } else {
            preferenceStore.markBackupFailure(
                userId = userId,
                failedAtEpochMs = clock(),
                message = result.exceptionOrNull()?.message
            )
        }
    }

    private suspend fun recordAutomaticFailure(userId: String, error: Throwable): Result<Unit> {
        val result = Result.failure<Unit>(error)
        recordBackupResult(userId, result)
        return result
    }

    private suspend fun <T> withBackupInProgress(block: suspend () -> Result<T>): Result<T> {
        activeBackupCount.update { it + 1 }
        return try {
            block()
        } catch (error: Throwable) {
            Result.failure(error)
        } finally {
            activeBackupCount.update { count -> (count - 1).coerceAtLeast(0) }
        }
    }

    private data class PendingRestore(
        val userId: String,
        val preview: BackupRestorePreview,
        val decryption: BackupEnvelopeDecryption
    )

    private data class PendingPasswordChange(
        val accessToken: String,
        val userId: String,
        val preview: BackupRestorePreview,
        val decryption: BackupEnvelopeDecryption
    )

    private companion object {
        private const val TAG = "BackupRepository"
    }
}
