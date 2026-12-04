package com.bladderdiary.app.data.backup

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 백업 DEK를 기기 안의 키로 감싸고 푸는 일을 맡는다. */
interface BackupLocalKeyWrapper {
    fun wrap(alias: String, plainBytes: ByteArray): String

    fun unwrap(alias: String, wrapped: String): ByteArray

    fun delete(alias: String)

    fun aliases(): List<String>
}

class AndroidKeystoreBackupKeyWrapper : BackupLocalKeyWrapper {
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    private val base64Encoder = Base64.getUrlEncoder().withoutPadding()
    private val base64Decoder = Base64.getUrlDecoder()

    override fun wrap(alias: String, plainBytes: ByteArray): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey(alias))
        return buildString {
            append(base64Encoder.encodeToString(cipher.iv))
            append(DELIMITER)
            append(base64Encoder.encodeToString(cipher.doFinal(plainBytes)))
        }
    }

    override fun unwrap(alias: String, wrapped: String): ByteArray {
        val parts = wrapped.split(DELIMITER, limit = 2)
        require(parts.size == 2) { "로컬 백업 키 형식이 올바르지 않습니다." }
        val secretKey = keyStore.getKey(alias, null) as? SecretKey
            ?: throw IllegalStateException("로컬 백업 키를 찾을 수 없습니다.")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey,
            GCMParameterSpec(GCM_TAG_LENGTH_BITS, base64Decoder.decode(parts[0]))
        )
        return cipher.doFinal(base64Decoder.decode(parts[1]))
    }

    override fun delete(alias: String) {
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
    }

    override fun aliases(): List<String> = keyStore.aliases().toList()

    private fun getOrCreateSecretKey(alias: String): SecretKey {
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val DELIMITER = "."
    }
}
