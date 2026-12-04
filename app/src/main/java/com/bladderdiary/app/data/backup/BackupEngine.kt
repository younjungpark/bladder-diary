package com.bladderdiary.app.data.backup

import com.bladderdiary.app.data.drive.DriveBackupFileClient
import com.bladderdiary.app.data.drive.DriveBackupFileMetadata
import java.util.UUID

class BackupEngine(
    private val localDataSource: BackupLocalDataSource,
    private val backupDekStore: BackupDekStore,
    private val driveBackupFileClient: DriveBackupFileClient,
    private val envelopeFactory: BackupEnvelopeFactory = BackupEnvelopeFactory(),
    private val backupKeyIdGenerator: () -> String = { UUID.randomUUID().toString() }
) {
    /**
     * 백업 비밀번호로 새 백업을 만든다.
     *
     * 저장된 백업 키가 있으면 같은 DEK와 백업 키 식별자를 다시 쓰고, 비밀번호 래핑만 새로 만든다.
     */
    suspend fun createBackupEnvelope(passphrase: CharArray): Result<String> = runCatching {
        val payload = localDataSource.exportPayload()
        val existing = backupDekStore.load()
        val creation = envelopeFactory.createWithPassword(
            payload = payload,
            passphrase = passphrase,
            backupKeyId = existing?.backupKeyId ?: backupKeyIdGenerator(),
            existingDekBytes = existing?.dekBytes
        )
        backupDekStore.save(creation.toStoredBackupDek())
        creation.envelopeJson
    }

    suspend fun createBackupEnvelopeWithStoredKey(): Result<String> = runCatching {
        val storedBackupDek = backupDekStore.load() ?: throw BackupMissingLocalKeyException()
        envelopeFactory.createWithStoredKey(
            payload = localDataSource.exportPayload(),
            storedBackupDek = storedBackupDek
        ).envelopeJson
    }

    suspend fun decryptEnvelope(
        envelopeJson: String,
        passphrase: CharArray
    ): Result<BackupEnvelopeDecryption> = runCatching {
        envelopeFactory.decrypt(
            envelopeJson = envelopeJson,
            passphrase = passphrase,
            legacyBackupKeyId = backupDekStore.loadLegacyBackupKeyId()
        )
    }

    /** 복호화한 백업을 기기에 반영하고, 이후 백업이 복원한 백업의 키와 비밀번호를 쓰게 한다. */
    suspend fun restoreDecrypted(
        decryption: BackupEnvelopeDecryption,
        mode: BackupRestoreMode = BackupRestoreMode.MERGE
    ): Result<BackupRestoreReport> = runCatching {
        val report = localDataSource.restorePayload(
            payload = decryption.payload,
            mode = mode
        )
        backupDekStore.save(
            StoredBackupDek(
                dekBytes = decryption.dekBytes,
                passwordEnvelope = decryption.passwordEnvelope,
                backupKeyId = decryption.backupKeyId
            )
        )
        report
    }

    suspend fun uploadLatestBackup(
        accessToken: String,
        passphrase: CharArray
    ): Result<DriveBackupFileMetadata> = runCatching {
        val envelopeJson = createBackupEnvelope(passphrase).getOrThrow()
        driveBackupFileClient.uploadLatestBackup(
            accessToken = accessToken,
            backupJson = envelopeJson
        )
    }

    suspend fun uploadLatestBackupWithStoredKey(
        accessToken: String
    ): Result<DriveBackupFileMetadata> = runCatching {
        val envelopeJson = createBackupEnvelopeWithStoredKey().getOrThrow()
        driveBackupFileClient.uploadLatestBackup(
            accessToken = accessToken,
            backupJson = envelopeJson
        )
    }

    suspend fun uploadReEncryptedBackup(
        accessToken: String,
        decryption: BackupEnvelopeDecryption,
        newPassphrase: CharArray
    ): Result<DriveBackupFileMetadata> = runCatching {
        val creation = envelopeFactory.reEncryptWithPassword(
            decryption = decryption,
            passphrase = newPassphrase
        )
        val metadata = driveBackupFileClient.uploadLatestBackup(
            accessToken = accessToken,
            backupJson = creation.envelopeJson
        )
        backupDekStore.save(creation.toStoredBackupDek())
        metadata
    }

    suspend fun downloadAndDecryptLatestBackup(
        accessToken: String,
        passphrase: CharArray
    ): Result<BackupEnvelopeDecryption> = runCatching {
        val envelopeJson = driveBackupFileClient.downloadLatestBackup(accessToken)
        decryptEnvelope(
            envelopeJson = envelopeJson,
            passphrase = passphrase
        ).getOrThrow()
    }

    private fun BackupEnvelopeCreation.toStoredBackupDek(): StoredBackupDek = StoredBackupDek(
        dekBytes = dekBytes.copyOf(),
        passwordEnvelope = passwordEnvelope,
        backupKeyId = backupKeyId
    )
}
