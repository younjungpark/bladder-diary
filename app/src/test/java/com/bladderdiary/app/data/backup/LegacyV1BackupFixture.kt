package com.bladderdiary.app.data.backup

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 1.0.8 이하 앱이 만들던 v1 백업 파일을 새 코드와 독립적으로 재현한다.
 *
 * v1은 DEK 래핑과 payload 암호화 AAD에 계정 식별자(`userId`)를 넣었고,
 * 봉투 평문 헤더에는 그 값을 적지 않았다.
 */
internal object LegacyV1BackupFixture {
    private const val AAD_PREFIX = "com.chausoft.bladderdiary.backup"
    private const val TEST_ITERATIONS = 1_000
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    data class LegacyBackup(val envelopeJson: String, val dekBytes: ByteArray)

    fun create(
        userId: String,
        passphrase: String,
        records: List<BackupRecordV1>,
        payloadId: String = "legacy-payload",
        createdAtEpochMs: Long = 1_770_000_000_000L
    ): LegacyBackup {
        val dek = ByteArray(32).also(random::nextBytes)
        val salt = ByteArray(16).also(random::nextBytes)
        val kek = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(passphrase.toCharArray(), salt, TEST_ITERATIONS, 256))
            .encoded
        val wrappedDek = encrypt(dek, kek, "$AAD_PREFIX|dek-wrap|1|$userId")
        val payloadJson = buildJsonObject {
            put("exportedAtEpochMs", createdAtEpochMs)
            put("sourceAppVersionName", "1.0.8")
            put("sourceAppVersionCode", 23)
            put("sourceDatabaseVersion", 8)
            put("userId", userId)
            put(
                "records",
                buildJsonArray {
                    records.forEach { record ->
                        add(BackupJson.encodeToJsonElement(BackupRecordV1.serializer(), record))
                    }
                }
            )
        }.toString()
        val encryptedPayload = encrypt(
            payloadJson.toByteArray(Charsets.UTF_8),
            dek,
            "$AAD_PREFIX|payload|1|$userId|$payloadId|$createdAtEpochMs"
        )
        val envelope = buildJsonObject {
            put("type", "com.chausoft.bladderdiary.backup")
            put("backupVersion", 1)
            put("payloadId", payloadId)
            put("createdAtEpochMs", createdAtEpochMs)
            put("appVersionName", "1.0.8")
            put("appVersionCode", 23)
            put("databaseVersion", 8)
            put(
                "encryption",
                buildJsonObject {
                    put("scheme", "BACKUP_AES_GCM_V1")
                    put("kdf", "PBKDF2WithHmacSHA256")
                    put("kdfSalt", encoder.encodeToString(salt))
                    put(
                        "kdfParams",
                        buildJsonObject {
                            put("iterations", TEST_ITERATIONS)
                            put("keyLengthBits", 256)
                        }
                    )
                    put("wrappedBackupDek", wrappedDek.toJson())
                }
            )
            put("payload", encryptedPayload.toJson())
        }.toString()
        return LegacyBackup(envelopeJson = envelope, dekBytes = dek)
    }

    private fun encrypt(plain: ByteArray, key: ByteArray, aad: String): BackupEncryptedValue {
        val nonce = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plain)
        return BackupEncryptedValue(
            nonce = encoder.encodeToString(nonce),
            ciphertext = encoder.encodeToString(encrypted.copyOfRange(0, encrypted.size - 16)),
            tag = encoder.encodeToString(encrypted.copyOfRange(encrypted.size - 16, encrypted.size))
        )
    }

    private fun BackupEncryptedValue.toJson() = buildJsonObject {
        put("nonce", nonce)
        put("ciphertext", ciphertext)
        put("tag", tag)
    }
}
