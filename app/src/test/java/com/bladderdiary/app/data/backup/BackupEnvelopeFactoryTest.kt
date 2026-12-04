package com.bladderdiary.app.data.backup

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupEnvelopeFactoryTest {
    private val factory = BackupEnvelopeFactory(clock = { 1_777_000_000_000L })

    @Test
    fun `v2 백업 envelope 생성 후 같은 비밀번호로 payload를 복원한다`() {
        val payload = backupPayload()
        val creation = factory.createWithPassword(
            payload = payload,
            passphrase = "backup-secret".toCharArray(),
            backupKeyId = "key-1"
        )

        val restored = factory.decrypt(
            envelopeJson = creation.envelopeJson,
            passphrase = "backup-secret".toCharArray(),
            legacyBackupKeyId = null
        )

        assertEquals(payload, restored.payload)
        assertEquals(creation.dekBytes.toList(), restored.dekBytes.toList())
        assertEquals(creation.passwordEnvelope, restored.passwordEnvelope)
        assertEquals("key-1", restored.backupKeyId)
        assertEquals(BackupEnvelope.CURRENT_BACKUP_VERSION, restored.backupVersion)
    }

    @Test
    fun `v2 백업 헤더에는 백업 키 식별자가 평문으로 있고 계정 식별자는 없다`() {
        val creation = factory.createWithPassword(
            payload = backupPayload(),
            passphrase = "backup-secret".toCharArray(),
            backupKeyId = "key-1"
        )

        val header = BackupJson.parseToJsonElement(creation.envelopeJson).jsonObject

        assertEquals("2", header.getValue("backupVersion").jsonPrimitive.content)
        assertEquals("key-1", header.getValue("backupKeyId").jsonPrimitive.content)
        assertFalse(creation.envelopeJson.contains("userId"))
    }

    @Test
    fun `백업 envelope에는 민감 기록 평문이 직접 노출되지 않는다`() {
        val creation = factory.createWithPassword(
            payload = backupPayload(),
            passphrase = "backup-secret".toCharArray(),
            backupKeyId = "key-1"
        )

        assertFalse(creation.envelopeJson.contains("민감메모XYZ"))
        assertFalse(creation.envelopeJson.contains("\"volumeMl\":250"))
        assertFalse(creation.envelopeJson.contains("\"urgency\":4"))
    }

    @Test
    fun `비밀번호가 다르면 복원에 실패한다`() {
        val creation = factory.createWithPassword(
            payload = backupPayload(),
            passphrase = "backup-secret".toCharArray(),
            backupKeyId = "key-1"
        )

        val error = runCatching {
            factory.decrypt(
                envelopeJson = creation.envelopeJson,
                passphrase = "wrong-secret".toCharArray(),
                legacyBackupKeyId = null
            )
        }.exceptionOrNull()

        assertTrue(error is BackupCryptoException)
    }

    @Test
    fun `헤더의 백업 키 식별자를 바꾸면 AAD 검증으로 복원에 실패한다`() {
        val creation = factory.createWithPassword(
            payload = backupPayload(),
            passphrase = "backup-secret".toCharArray(),
            backupKeyId = "key-1"
        )
        val tampered = creation.envelopeJson.replace("\"key-1\"", "\"key-2\"")

        val error = runCatching {
            factory.decrypt(
                envelopeJson = tampered,
                passphrase = "backup-secret".toCharArray(),
                legacyBackupKeyId = null
            )
        }.exceptionOrNull()

        assertTrue(error is BackupCryptoException)
    }

    @Test
    fun `복호화한 백업은 같은 payload와 백업 키 식별자로 새 비밀번호로 다시 암호화할 수 있다`() {
        val payload = backupPayload()
        val creation = factory.createWithPassword(
            payload = payload,
            passphrase = "old-secret".toCharArray(),
            backupKeyId = "key-1"
        )
        val decryption = factory.decrypt(
            envelopeJson = creation.envelopeJson,
            passphrase = "old-secret".toCharArray(),
            legacyBackupKeyId = null
        )

        val changed = factory.reEncryptWithPassword(
            decryption = decryption,
            passphrase = "new-secret".toCharArray()
        )

        val changedDecryption = factory.decrypt(
            envelopeJson = changed.envelopeJson,
            passphrase = "new-secret".toCharArray(),
            legacyBackupKeyId = null
        )
        val oldPasswordError = runCatching {
            factory.decrypt(
                envelopeJson = changed.envelopeJson,
                passphrase = "old-secret".toCharArray(),
                legacyBackupKeyId = null
            )
        }.exceptionOrNull()

        assertEquals(payload, changedDecryption.payload)
        assertEquals("key-1", changed.backupKeyId)
        assertEquals(creation.dekBytes.toList(), changed.dekBytes.toList())
        assertTrue(oldPasswordError is BackupCryptoException)
    }

    @Test
    fun `v1 백업은 같은 예전 계정 식별자를 가진 기기에서 복원된다`() {
        val legacy = LegacyV1BackupFixture.create(
            userId = "legacy-user",
            passphrase = "backup-secret",
            records = backupPayload().records
        )

        val decryption = factory.decrypt(
            envelopeJson = legacy.envelopeJson,
            passphrase = "backup-secret".toCharArray(),
            legacyBackupKeyId = "legacy-user"
        )

        assertEquals(backupPayload().records, decryption.payload.records)
        assertEquals("legacy-user", decryption.backupKeyId)
        assertEquals(BackupEnvelope.LEGACY_BACKUP_VERSION, decryption.backupVersion)
        assertEquals(legacy.dekBytes.toList(), decryption.dekBytes.toList())
    }

    @Test
    fun `v1 백업을 다른 예전 계정 식별자로 풀면 예전 백업 안내 오류가 난다`() {
        val legacy = LegacyV1BackupFixture.create(
            userId = "legacy-user",
            passphrase = "backup-secret",
            records = backupPayload().records
        )

        val error = runCatching {
            factory.decrypt(
                envelopeJson = legacy.envelopeJson,
                passphrase = "backup-secret".toCharArray(),
                legacyBackupKeyId = "other-user"
            )
        }.exceptionOrNull()

        assertTrue(error is BackupLegacyBackupException)
    }

    @Test
    fun `예전 계정 식별자가 없는 새 설치에서 v1 백업은 복원할 수 없다고 안내한다`() {
        val legacy = LegacyV1BackupFixture.create(
            userId = "legacy-user",
            passphrase = "backup-secret",
            records = backupPayload().records
        )

        val error = runCatching {
            factory.decrypt(
                envelopeJson = legacy.envelopeJson,
                passphrase = "backup-secret".toCharArray(),
                legacyBackupKeyId = null
            )
        }.exceptionOrNull()

        assertTrue(error is BackupLegacyBackupUnavailableException)
    }

    @Test
    fun `이관한 저장 백업 키로 비밀번호 없이 만든 v2 백업을 새 설치 기기에서 복원한다`() {
        val legacy = LegacyV1BackupFixture.create(
            userId = "legacy-user",
            passphrase = "backup-secret",
            records = emptyList()
        )
        val legacyEnvelope = BackupJson.decodeFromString<BackupEnvelope>(legacy.envelopeJson)
        val migratedKey = StoredBackupDek(
            dekBytes = legacy.dekBytes,
            passwordEnvelope = legacyEnvelope.encryption,
            backupKeyId = "legacy-user"
        )

        val creation = factory.createWithStoredKey(
            payload = backupPayload(),
            storedBackupDek = migratedKey
        )
        val decryption = factory.decrypt(
            envelopeJson = creation.envelopeJson,
            passphrase = "backup-secret".toCharArray(),
            legacyBackupKeyId = null
        )

        assertEquals(backupPayload(), decryption.payload)
        assertEquals("legacy-user", decryption.backupKeyId)
    }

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
                urgency = 4,
                hasIncontinence = true,
                isNocturia = true
            )
        )
    )
}
