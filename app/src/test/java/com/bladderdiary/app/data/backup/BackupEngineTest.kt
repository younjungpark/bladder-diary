package com.bladderdiary.app.data.backup

import com.bladderdiary.app.data.drive.DriveBackupFileClient
import com.bladderdiary.app.data.drive.DriveBackupFileMetadata
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupEngineTest {
    @Test
    fun `비밀번호 백업은 암호화 envelope를 업로드하고 새 백업 키 식별자로 로컬 키를 저장한다`() = runTest {
        val localDataSource = FakeBackupLocalDataSource(payload = backupPayload())
        val dekStore = FakeBackupDekStore()
        val driveClient = FakeDriveBackupFileClient()
        val engine = engine(localDataSource, dekStore, driveClient, keyId = "new-key")

        val metadata = engine.uploadLatestBackup(
            accessToken = "drive-token",
            passphrase = "backup-secret".toCharArray()
        ).getOrThrow()

        assertEquals("drive-token", driveClient.lastUploadToken)
        assertEquals("backup-file", metadata.fileId)
        assertNotNull(driveClient.backupJson)
        assertEquals("new-key", dekStore.load()?.backupKeyId)
        assertTrue(localDataSource.restoreCalls.isEmpty())
    }

    @Test
    fun `저장된 백업 키가 있으면 같은 DEK와 백업 키 식별자를 다시 쓴다`() = runTest {
        val dekStore = FakeBackupDekStore()
        val engine = engine(
            FakeBackupLocalDataSource(payload = backupPayload()),
            dekStore,
            FakeDriveBackupFileClient(),
            keyId = "first-key"
        )
        engine.createBackupEnvelope("old-secret".toCharArray()).getOrThrow()
        val firstKey = dekStore.load()!!

        val secondEngine = engine(
            FakeBackupLocalDataSource(payload = backupPayload()),
            dekStore,
            FakeDriveBackupFileClient(),
            keyId = "unused-key"
        )
        secondEngine.createBackupEnvelope("new-secret".toCharArray()).getOrThrow()

        assertEquals("first-key", dekStore.load()?.backupKeyId)
        assertEquals(firstKey.dekBytes.toList(), dekStore.load()?.dekBytes?.toList())
    }

    @Test
    fun `복원하면 저장된 백업 키를 복원한 백업의 키와 식별자로 바꾼다`() = runTest {
        val payload = backupPayload()
        val driveClient = FakeDriveBackupFileClient()
        val sourceDekStore = FakeBackupDekStore()
        engine(
            FakeBackupLocalDataSource(payload),
            sourceDekStore,
            driveClient,
            keyId = "source-key"
        )
            .uploadLatestBackup("drive-token", "backup-secret".toCharArray())
            .getOrThrow()

        val restoreLocalDataSource = FakeBackupLocalDataSource(payload = payload)
        val restoreDekStore = FakeBackupDekStore()
        val restoreEngine = engine(
            restoreLocalDataSource,
            restoreDekStore,
            driveClient,
            keyId = "target-key"
        )
        restoreEngine.createBackupEnvelope("target-secret".toCharArray()).getOrThrow()

        val decryption = restoreEngine.downloadAndDecryptLatestBackup(
            accessToken = "drive-token",
            passphrase = "backup-secret".toCharArray()
        ).getOrThrow()
        val report = restoreEngine.restoreDecrypted(decryption).getOrThrow()

        assertEquals(BackupRestoreMode.MERGE, report.mode)
        assertEquals("drive-token", driveClient.lastDownloadToken)
        assertEquals(payload, restoreLocalDataSource.restoreCalls.single().payload)
        assertEquals(sourceDekStore.load(), restoreDekStore.load())
    }

    @Test
    fun `v1 백업은 이 기기의 예전 계정 식별자로 복원하고 그 식별자를 백업 키로 저장한다`() = runTest {
        val legacy = LegacyV1BackupFixture.create(
            userId = "legacy-user",
            passphrase = "backup-secret",
            records = backupPayload().records
        )
        val localDataSource = FakeBackupLocalDataSource(payload = backupPayload())
        val dekStore = FakeBackupDekStore(legacyBackupKeyId = "legacy-user")
        val engine = engine(localDataSource, dekStore, FakeDriveBackupFileClient(), "new-key")

        val decryption = engine.decryptEnvelope(
            envelopeJson = legacy.envelopeJson,
            passphrase = "backup-secret".toCharArray()
        ).getOrThrow()
        engine.restoreDecrypted(decryption, BackupRestoreMode.REPLACE).getOrThrow()

        assertEquals(backupPayload().records, localDataSource.restoreCalls.single().payload.records)
        assertEquals("legacy-user", dekStore.load()?.backupKeyId)
        assertEquals(legacy.dekBytes.toList(), dekStore.load()?.dekBytes?.toList())
    }

    @Test
    fun `저장된 로컬 DEK가 없으면 자동 백업 envelope 생성은 실패한다`() = runTest {
        val engine = engine(
            FakeBackupLocalDataSource(payload = backupPayload()),
            FakeBackupDekStore(),
            FakeDriveBackupFileClient(),
            keyId = "new-key"
        )

        val error = engine.createBackupEnvelopeWithStoredKey().exceptionOrNull()

        assertTrue(error is BackupMissingLocalKeyException)
    }

    @Test
    fun `비밀번호 변경은 기존 백업 내용을 새 비밀번호 envelope로 다시 업로드한다`() = runTest {
        val payload = backupPayload()
        val localDataSource = FakeBackupLocalDataSource(payload = payload)
        val dekStore = FakeBackupDekStore()
        val driveClient = FakeDriveBackupFileClient()
        val engine = engine(localDataSource, dekStore, driveClient, keyId = "key-1")
        engine.uploadLatestBackup(
            accessToken = "drive-token",
            passphrase = "old-secret".toCharArray()
        ).getOrThrow()
        val decryption = engine.downloadAndDecryptLatestBackup(
            accessToken = "drive-token",
            passphrase = "old-secret".toCharArray()
        ).getOrThrow()

        engine.uploadReEncryptedBackup(
            accessToken = "drive-token",
            decryption = decryption,
            newPassphrase = "new-secret".toCharArray()
        ).getOrThrow()

        val oldPasswordError = engine.downloadAndDecryptLatestBackup(
            accessToken = "drive-token",
            passphrase = "old-secret".toCharArray()
        ).exceptionOrNull()
        val changedDecryption = engine.downloadAndDecryptLatestBackup(
            accessToken = "drive-token",
            passphrase = "new-secret".toCharArray()
        ).getOrThrow()

        assertEquals(payload, changedDecryption.payload)
        assertTrue(oldPasswordError is BackupCryptoException)
        assertEquals("key-1", dekStore.load()?.backupKeyId)
        assertTrue(localDataSource.restoreCalls.isEmpty())
    }

    private fun engine(
        localDataSource: BackupLocalDataSource,
        dekStore: BackupDekStore,
        driveClient: DriveBackupFileClient,
        keyId: String
    ) = BackupEngine(
        localDataSource = localDataSource,
        backupDekStore = dekStore,
        driveBackupFileClient = driveClient,
        envelopeFactory = BackupEnvelopeFactory(clock = { 1_777_000_000_000L }),
        backupKeyIdGenerator = { keyId }
    )

    private fun backupPayload(): BackupPlainPayloadV2 = BackupPlainPayloadV2(
        exportedAtEpochMs = 1_777_000_000_000L,
        sourceAppVersionName = "1.1.0",
        sourceAppVersionCode = 24,
        sourceDatabaseVersion = 9,
        records = listOf(
            BackupRecordV1(
                localId = "record-1",
                voidedAtEpochMs = 1_776_999_900_000L,
                localDate = "2026-04-20",
                isDeleted = false,
                updatedAtEpochMs = 1_776_999_950_000L,
                memo = "민감메모XYZ",
                volumeMl = 250,
                urgency = 4
            )
        )
    )
}

internal class FakeBackupLocalDataSource(private val payload: BackupPlainPayloadV2) :
    BackupLocalDataSource {
    val restoreCalls = mutableListOf<RestoreCall>()

    override suspend fun exportPayload(): BackupPlainPayloadV2 = payload

    override suspend fun restorePayload(
        payload: BackupPlainPayloadV2,
        mode: BackupRestoreMode
    ): BackupRestoreReport {
        restoreCalls += RestoreCall(payload = payload, mode = mode)
        return BackupRestoreReport(
            mode = mode,
            restoredCount = payload.records.size,
            replacedExistingCount = 0,
            keptLocalNewerCount = 0,
            deletedExistingCount = 0
        )
    }

    data class RestoreCall(val payload: BackupPlainPayloadV2, val mode: BackupRestoreMode)
}

internal class FakeBackupDekStore(private var legacyBackupKeyId: String? = null) : BackupDekStore {
    private var stored: StoredBackupDek? = null

    override suspend fun load(): StoredBackupDek? = stored

    override suspend fun save(storedBackupDek: StoredBackupDek) {
        stored = storedBackupDek
    }

    override suspend fun loadLegacyBackupKeyId(): String? = legacyBackupKeyId

    override suspend fun saveLegacyBackupKeyId(backupKeyId: String) {
        legacyBackupKeyId = backupKeyId
    }

    override suspend fun clear() {
        stored = null
        legacyBackupKeyId = null
    }
}

private class FakeDriveBackupFileClient : DriveBackupFileClient {
    var backupJson: String? = null
    var lastUploadToken: String? = null
    var lastDownloadToken: String? = null

    override suspend fun uploadLatestBackup(
        accessToken: String,
        backupJson: String
    ): DriveBackupFileMetadata {
        lastUploadToken = accessToken
        this.backupJson = backupJson
        return DriveBackupFileMetadata(
            fileId = "backup-file",
            fileName = BACKUP_FILE_NAME,
            modifiedTime = "2026-05-17T00:00:00Z"
        )
    }

    override suspend fun downloadLatestBackup(accessToken: String): String {
        lastDownloadToken = accessToken
        return backupJson ?: throw BackupNotFoundException()
    }
}
