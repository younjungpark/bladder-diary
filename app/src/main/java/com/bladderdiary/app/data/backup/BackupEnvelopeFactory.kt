package com.bladderdiary.app.data.backup

import kotlinx.datetime.Clock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.util.UUID

class BackupEnvelopeFactory(
    private val crypto: BackupCrypto = BackupCrypto(),
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() }
) {
    fun createWithPassword(
        payload: BackupPlainPayloadV2,
        passphrase: CharArray,
        backupKeyId: String,
        existingDekBytes: ByteArray? = null
    ): BackupEnvelopeCreation {
        BackupPayloadValidator.validate(payload)
        val dekBytes = existingDekBytes ?: crypto.generateBackupDek()
        val passwordEnvelope = crypto.createPasswordEnvelope(
            dekBytes = dekBytes,
            passphrase = passphrase,
            backupKeyId = backupKeyId
        )
        return createEnvelope(
            payload = payload,
            dekBytes = dekBytes,
            passwordEnvelope = passwordEnvelope,
            backupKeyId = backupKeyId
        )
    }

    fun createWithStoredKey(
        payload: BackupPlainPayloadV2,
        storedBackupDek: StoredBackupDek
    ): BackupEnvelopeCreation {
        BackupPayloadValidator.validate(payload)
        return createEnvelope(
            payload = payload,
            dekBytes = storedBackupDek.dekBytes,
            passwordEnvelope = storedBackupDek.passwordEnvelope,
            backupKeyId = storedBackupDek.backupKeyId
        )
    }

    fun reEncryptWithPassword(
        decryption: BackupEnvelopeDecryption,
        passphrase: CharArray
    ): BackupEnvelopeCreation = createWithPassword(
        payload = decryption.payload,
        passphrase = passphrase,
        backupKeyId = decryption.backupKeyId,
        existingDekBytes = decryption.dekBytes
    )

    /**
     * 백업 봉투를 복호화한다.
     *
     * v2는 헤더의 백업 키 식별자로 푼다. v1은 헤더에 식별자가 없으므로 이 기기에 남겨 둔
     * 예전 계정 식별자([legacyBackupKeyId])로만 풀 수 있다.
     *
     * @param legacyBackupKeyId 1.0.x에서 이관한 예전 계정 식별자다. 새로 설치한 기기에는 없다.
     * @throws BackupLegacyBackupUnavailableException v1 백업인데 이 기기에 예전 계정 식별자가 없을 때
     * @throws BackupLegacyBackupException v1 백업을 비밀번호나 예전 계정 식별자가 맞지 않아 풀지 못했을 때
     */
    fun decrypt(
        envelopeJson: String,
        passphrase: CharArray,
        legacyBackupKeyId: String?
    ): BackupEnvelopeDecryption {
        val envelope = runCatching {
            BackupJson.decodeFromString<BackupEnvelope>(envelopeJson)
        }.getOrElse {
            throw BackupValidationException("백업 파일 형식이 올바르지 않습니다.")
        }
        validateEnvelope(envelope)
        return when (envelope.backupVersion) {
            BackupEnvelope.LEGACY_BACKUP_VERSION -> {
                val backupKeyId = legacyBackupKeyId?.takeIf { it.isNotBlank() }
                    ?: throw BackupLegacyBackupUnavailableException()
                val (dekBytes, payloadJson) = try {
                    decryptPayloadJson(envelope, passphrase, backupKeyId)
                } catch (error: BackupCryptoException) {
                    throw BackupLegacyBackupException(error)
                }
                val payload = decodePayload<BackupPlainPayloadV1>(payloadJson).toV2()
                envelope.toDecryption(payload, dekBytes, backupKeyId)
            }

            else -> {
                val backupKeyId = envelope.backupKeyId?.takeIf { it.isNotBlank() }
                    ?: throw BackupValidationException("백업 키 식별자가 비어 있습니다.")
                val (dekBytes, payloadJson) = decryptPayloadJson(envelope, passphrase, backupKeyId)
                val payload = decodePayload<BackupPlainPayloadV2>(payloadJson)
                envelope.toDecryption(payload, dekBytes, backupKeyId)
            }
        }
    }

    private fun decryptPayloadJson(
        envelope: BackupEnvelope,
        passphrase: CharArray,
        backupKeyId: String
    ): Pair<ByteArray, String> {
        val dekBytes = crypto.unwrapBackupDek(
            encryption = envelope.encryption,
            passphrase = passphrase,
            backupKeyId = backupKeyId
        )
        val payloadJson = crypto.decryptPayloadJson(
            encryptedValue = envelope.payload,
            dekBytes = dekBytes,
            backupVersion = envelope.backupVersion,
            backupKeyId = backupKeyId,
            payloadId = envelope.payloadId,
            createdAtEpochMs = envelope.createdAtEpochMs
        )
        return dekBytes to payloadJson
    }

    private inline fun <reified T> decodePayload(payloadJson: String): T = runCatching {
        BackupJson.decodeFromString<T>(payloadJson)
    }.getOrElse {
        throw BackupValidationException("백업 데이터 형식이 올바르지 않습니다.")
    }

    private fun BackupEnvelope.toDecryption(
        payload: BackupPlainPayloadV2,
        dekBytes: ByteArray,
        backupKeyId: String
    ): BackupEnvelopeDecryption {
        BackupPayloadValidator.validate(payload)
        return BackupEnvelopeDecryption(
            payload = payload,
            dekBytes = dekBytes,
            passwordEnvelope = encryption,
            backupKeyId = backupKeyId,
            backupVersion = backupVersion,
            createdAtEpochMs = createdAtEpochMs,
            appVersionName = appVersionName,
            appVersionCode = appVersionCode,
            databaseVersion = databaseVersion
        )
    }

    private fun createEnvelope(
        payload: BackupPlainPayloadV2,
        dekBytes: ByteArray,
        passwordEnvelope: BackupEncryptionManifest,
        backupKeyId: String
    ): BackupEnvelopeCreation {
        require(backupKeyId.isNotBlank()) { "백업 키 식별자가 비어 있습니다." }
        val createdAtEpochMs = clock()
        val payloadId = UUID.randomUUID().toString()
        val encryptedPayload = crypto.encryptPayload(
            payload = payload,
            dekBytes = dekBytes,
            backupKeyId = backupKeyId,
            payloadId = payloadId,
            createdAtEpochMs = createdAtEpochMs
        )
        val envelope = BackupEnvelope(
            backupKeyId = backupKeyId,
            payloadId = payloadId,
            createdAtEpochMs = createdAtEpochMs,
            appVersionName = payload.sourceAppVersionName,
            appVersionCode = payload.sourceAppVersionCode,
            databaseVersion = payload.sourceDatabaseVersion,
            encryption = passwordEnvelope,
            payload = encryptedPayload
        )
        return BackupEnvelopeCreation(
            envelopeJson = BackupJson.encodeToString(envelope),
            dekBytes = dekBytes,
            passwordEnvelope = passwordEnvelope,
            backupKeyId = backupKeyId
        )
    }

    private fun validateEnvelope(envelope: BackupEnvelope) {
        if (envelope.type != BackupEnvelope.BACKUP_TYPE) {
            throw BackupValidationException("지원하지 않는 백업 파일입니다.")
        }
        if (envelope.backupVersion !in SUPPORTED_BACKUP_VERSIONS) {
            throw BackupValidationException("지원하지 않는 백업 버전입니다.")
        }
        if (envelope.payloadId.isBlank()) {
            throw BackupValidationException("백업 payload 식별자가 비어 있습니다.")
        }
    }

    private companion object {
        private val SUPPORTED_BACKUP_VERSIONS = setOf(
            BackupEnvelope.LEGACY_BACKUP_VERSION,
            BackupEnvelope.CURRENT_BACKUP_VERSION
        )
    }
}
