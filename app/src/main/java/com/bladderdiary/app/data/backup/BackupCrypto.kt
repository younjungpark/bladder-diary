package com.bladderdiary.app.data.backup

import kotlinx.serialization.encodeToString
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 백업 암호화를 담당한다.
 *
 * DEK 래핑 AAD는 v1 문자열(`...|dek-wrap|1|<백업 키 식별자>`)을 버전과 상관없이 그대로 쓴다.
 * 1.0.x에서 저장해 둔 `passwordEnvelope`을 비밀번호 없이 v2 자동 백업에 계속 쓰기 위해서다.
 * payload AAD에는 봉투의 백업 버전을 넣는다.
 */
class BackupCrypto {
    private val secureRandom = SecureRandom()
    private val base64UrlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val base64UrlDecoder = Base64.getUrlDecoder()

    fun generateBackupDek(): ByteArray = randomBytes(KEY_SIZE_BYTES)

    fun createPasswordEnvelope(
        dekBytes: ByteArray,
        passphrase: CharArray,
        backupKeyId: String
    ): BackupEncryptionManifest {
        val derived = deriveKek(passphrase)
        return BackupEncryptionManifest(
            kdfSalt = derived.saltBase64,
            kdfParams = BackupKdfParams(
                iterations = derived.iterations,
                keyLengthBits = derived.keyLengthBits
            ),
            wrappedBackupDek = encryptBytes(
                plainBytes = dekBytes,
                keyBytes = derived.keyBytes,
                aad = buildDekWrapAad(backupKeyId)
            )
        )
    }

    fun unwrapBackupDek(
        encryption: BackupEncryptionManifest,
        passphrase: CharArray,
        backupKeyId: String
    ): ByteArray = runCatching {
        require(encryption.scheme == BackupEncryptionManifest.BACKUP_ENCRYPTION_SCHEME) {
            "지원하지 않는 백업 암호화 방식입니다."
        }
        require(encryption.kdf == BackupEncryptionManifest.BACKUP_KDF) {
            "지원하지 않는 백업 KDF입니다."
        }
        val derived = deriveKek(
            passphrase = passphrase,
            saltBase64 = encryption.kdfSalt,
            iterations = encryption.kdfParams.iterations,
            keyLengthBits = encryption.kdfParams.keyLengthBits
        )
        decryptBytes(
            encryptedValue = encryption.wrappedBackupDek,
            keyBytes = derived.keyBytes,
            aad = buildDekWrapAad(backupKeyId)
        )
    }.getOrElse { throw BackupCryptoException(it) }

    fun encryptPayload(
        payload: BackupPlainPayloadV2,
        dekBytes: ByteArray,
        backupKeyId: String,
        payloadId: String,
        createdAtEpochMs: Long
    ): BackupEncryptedValue {
        val plainBytes = BackupJson.encodeToString(payload).toByteArray(Charsets.UTF_8)
        return encryptBytes(
            plainBytes = plainBytes,
            keyBytes = dekBytes,
            aad = buildPayloadAad(
                backupVersion = BackupEnvelope.CURRENT_BACKUP_VERSION,
                backupKeyId = backupKeyId,
                payloadId = payloadId,
                createdAtEpochMs = createdAtEpochMs
            )
        )
    }

    fun decryptPayloadJson(
        encryptedValue: BackupEncryptedValue,
        dekBytes: ByteArray,
        backupVersion: Int,
        backupKeyId: String,
        payloadId: String,
        createdAtEpochMs: Long
    ): String = runCatching {
        decryptBytes(
            encryptedValue = encryptedValue,
            keyBytes = dekBytes,
            aad = buildPayloadAad(
                backupVersion = backupVersion,
                backupKeyId = backupKeyId,
                payloadId = payloadId,
                createdAtEpochMs = createdAtEpochMs
            )
        ).toString(Charsets.UTF_8)
    }.getOrElse { throw BackupCryptoException(it) }

    private fun deriveKek(
        passphrase: CharArray,
        saltBase64: String = randomBase64Url(SALT_BYTES),
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        keyLengthBits: Int = DEFAULT_PBKDF2_KEY_LENGTH_BITS
    ): DerivedBackupKek {
        require(passphrase.isNotEmpty()) { "백업 비밀번호를 입력해주세요." }
        val salt = decodeBase64Url(saltBase64)
        val keySpec = PBEKeySpec(passphrase, salt, iterations, keyLengthBits)
        val keyFactory = SecretKeyFactory.getInstance(BackupEncryptionManifest.BACKUP_KDF)
        val keyBytes = keyFactory.generateSecret(keySpec).encoded
        keySpec.clearPassword()
        return DerivedBackupKek(
            saltBase64 = saltBase64,
            iterations = iterations,
            keyLengthBits = keyLengthBits,
            keyBytes = keyBytes
        )
    }

    private fun encryptBytes(
        plainBytes: ByteArray,
        keyBytes: ByteArray,
        aad: String
    ): BackupEncryptedValue {
        val nonce = randomBytes(GCM_NONCE_BYTES)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val key = SecretKeySpec(keyBytes, AES_ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plainBytes)
        val cipherText = encrypted.copyOfRange(0, encrypted.size - GCM_TAG_BYTES)
        val tag = encrypted.copyOfRange(encrypted.size - GCM_TAG_BYTES, encrypted.size)
        return BackupEncryptedValue(
            nonce = encodeBase64Url(nonce),
            ciphertext = encodeBase64Url(cipherText),
            tag = encodeBase64Url(tag)
        )
    }

    private fun decryptBytes(
        encryptedValue: BackupEncryptedValue,
        keyBytes: ByteArray,
        aad: String
    ): ByteArray {
        val nonce = decodeBase64Url(encryptedValue.nonce)
        val cipherText = decodeBase64Url(encryptedValue.ciphertext)
        val tag = decodeBase64Url(encryptedValue.tag)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val key = SecretKeySpec(keyBytes, AES_ALGORITHM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(cipherText + tag)
    }

    private fun buildDekWrapAad(backupKeyId: String): String =
        "$BACKUP_AAD_PREFIX|dek-wrap|$DEK_WRAP_AAD_VERSION|$backupKeyId"

    private fun buildPayloadAad(
        backupVersion: Int,
        backupKeyId: String,
        payloadId: String,
        createdAtEpochMs: Long
    ): String = "$BACKUP_AAD_PREFIX|payload|$backupVersion|" +
        "$backupKeyId|$payloadId|$createdAtEpochMs"

    private fun randomBytes(size: Int): ByteArray = ByteArray(size).also(secureRandom::nextBytes)

    private fun randomBase64Url(size: Int): String = encodeBase64Url(randomBytes(size))

    private fun encodeBase64Url(value: ByteArray): String = base64UrlEncoder.encodeToString(value)

    private fun decodeBase64Url(value: String): ByteArray = base64UrlDecoder.decode(value)

    private data class DerivedBackupKek(
        val saltBase64: String,
        val iterations: Int,
        val keyLengthBits: Int,
        val keyBytes: ByteArray
    )

    companion object {
        const val DEFAULT_PBKDF2_ITERATIONS = 210_000
        const val DEFAULT_PBKDF2_KEY_LENGTH_BITS = 256
        private const val DEK_WRAP_AAD_VERSION = 1
        private const val KEY_SIZE_BYTES = 32
        private const val SALT_BYTES = 16
        private const val GCM_NONCE_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val AES_ALGORITHM = "AES"
        private const val BACKUP_AAD_PREFIX = "com.chausoft.bladderdiary.backup"
    }
}
