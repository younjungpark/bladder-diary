package com.bladderdiary.app.data.backup

import android.util.Log
import com.bladderdiary.app.data.drive.DriveAuthorizationClient
import com.bladderdiary.app.data.drive.DriveAuthorizationResult
import com.bladderdiary.app.domain.model.BackupRepository
import com.bladderdiary.app.domain.model.BackupRestorePreview
import com.bladderdiary.app.domain.model.BackupSettingsState
import com.bladderdiary.app.worker.BackupWorkScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import java.util.UUID

class BackupRepositoryImpl(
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

    override fun observeState(): Flow<BackupSettingsState> = combine(
        preferenceStore.observe(),
        activeBackupCount.map { it > 0 }
    ) { storedState, isRunning ->
        storedState.copy(isBackupRunning = isRunning)
    }

    override suspend fun backupToDrive(accessToken: String, passphrase: CharArray): Result<Unit> =
        withBackupInProgress {
            val result = backupEngine.uploadLatestBackup(
                accessToken = accessToken,
                passphrase = passphrase
            ).map { Unit }
            recordBackupResult(result)
            result
        }

    override suspend fun backupToDriveWithStoredKey(accessToken: String): Result<Unit> =
        withBackupInProgress {
            val result = backupEngine.uploadLatestBackupWithStoredKey(accessToken).map { Unit }
            recordBackupResult(result)
            result
        }

    override suspend fun createManualBackup(passphrase: CharArray): Result<String> =
        withBackupInProgress {
            backupEngine.createBackupEnvelope(passphrase)
        }

    override suspend fun createManualBackupWithStoredKey(): Result<String> = withBackupInProgress {
        backupEngine.createBackupEnvelopeWithStoredKey()
    }

    override suspend fun prepareDriveRestore(
        accessToken: String,
        passphrase: CharArray
    ): Result<BackupRestorePreview> = withBackupInProgress {
        backupEngine.downloadAndDecryptLatestBackup(
            accessToken = accessToken,
            passphrase = passphrase
        ).mapCatching { decryption ->
            cachePendingRestore(decryption)
        }
    }

    override suspend fun prepareManualRestore(
        envelopeJson: String,
        passphrase: CharArray
    ): Result<BackupRestorePreview> = withBackupInProgress {
        backupEngine.decryptEnvelope(
            envelopeJson = envelopeJson,
            passphrase = passphrase
        ).mapCatching { decryption ->
            cachePendingRestore(decryption)
        }
    }

    override suspend fun prepareDriveBackupPasswordChange(
        accessToken: String,
        currentPassphrase: CharArray
    ): Result<BackupRestorePreview> = withBackupInProgress {
        backupEngine.downloadAndDecryptLatestBackup(
            accessToken = accessToken,
            passphrase = currentPassphrase
        ).mapCatching { decryption ->
            cachePendingPasswordChange(
                accessToken = accessToken,
                decryption = decryption
            )
        }
    }

    override suspend fun confirmDriveBackupPasswordChange(newPassphrase: CharArray): Result<Unit> =
        withBackupInProgress {
            val passwordChange = passwordChangeMutex.withLock {
                pendingPasswordChange ?: throw IllegalStateException(
                    "비밀번호를 변경할 백업 확인 정보가 없습니다."
                )
            }

            val result = backupEngine.uploadReEncryptedBackup(
                accessToken = passwordChange.accessToken,
                decryption = passwordChange.decryption,
                newPassphrase = newPassphrase
            ).map { Unit }
            recordBackupResult(result)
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
        if (isEnabled) {
            val state = preferenceStore.read()
            if (!state.isDriveBackupConnected) {
                throw BackupPermissionException("먼저 백업 비밀번호로 Google Drive 백업을 한 번 만들어주세요.")
            }
            preferenceStore.setAutoBackupEnabled(true)
            scheduler.request()
        } else {
            preferenceStore.setAutoBackupEnabled(false)
            scheduler.cancel()
        }
    }

    override suspend fun runAutomaticBackup(): Result<Unit> = withBackupInProgress {
        val settings = preferenceStore.read()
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
                    error = BackupPermissionException("Google Drive 권한을 다시 확인해 주세요.")
                )
            }

            DriveAuthorizationResult.Denied -> {
                logWarning("Automatic backup Drive authorization denied", null)
                return@withBackupInProgress recordAutomaticFailure(
                    error = BackupPermissionException("Google Drive 권한이 거부되었습니다.")
                )
            }

            is DriveAuthorizationResult.Unavailable -> {
                logWarning(
                    "Automatic backup Drive authorization unavailable: ${authResult.reason}",
                    null
                )
                return@withBackupInProgress recordAutomaticFailure(
                    error = BackupPermissionException(authResult.reason)
                )
            }
        }
        val result = backupEngine.uploadLatestBackupWithStoredKey(accessToken).map { Unit }
        recordBackupResult(result)
        logInfo("Automatic backup finished success=${result.isSuccess}")
        result
    }

    private suspend fun cachePendingRestore(
        decryption: BackupEnvelopeDecryption
    ): BackupRestorePreview {
        val preview = decryption.toPreview()
        restoreMutex.withLock {
            pendingRestore = PendingRestore(
                preview = preview,
                decryption = decryption
            )
        }
        return preview
    }

    private suspend fun cachePendingPasswordChange(
        accessToken: String,
        decryption: BackupEnvelopeDecryption
    ): BackupRestorePreview {
        val preview = decryption.toPreview()
        passwordChangeMutex.withLock {
            pendingPasswordChange = PendingPasswordChange(
                accessToken = accessToken,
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

    private suspend fun recordBackupResult(result: Result<Unit>) {
        if (result.isSuccess) {
            preferenceStore.markBackupSuccess(clock())
        } else {
            preferenceStore.markBackupFailure(
                failedAtEpochMs = clock(),
                message = result.exceptionOrNull()?.message
            )
        }
    }

    private suspend fun recordAutomaticFailure(error: Throwable): Result<Unit> {
        val result = Result.failure<Unit>(error)
        recordBackupResult(result)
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
        val preview: BackupRestorePreview,
        val decryption: BackupEnvelopeDecryption
    )

    private data class PendingPasswordChange(
        val accessToken: String,
        val preview: BackupRestorePreview,
        val decryption: BackupEnvelopeDecryption
    )

    private companion object {
        private const val TAG = "BackupRepository"
    }
}
