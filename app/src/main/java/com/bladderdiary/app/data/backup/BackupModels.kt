package com.bladderdiary.app.data.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val BACKUP_FILE_NAME = "bladderdiary-backup-v1.json"
const val BACKUP_FILE_EXTENSION = "bdbackup"

/**
 * 백업 파일의 평문 봉투다.
 *
 * v1(1.0.x)은 백업 키 식별자를 헤더에 적지 않고 계정 식별자를 AAD에만 넣었다.
 * v2부터는 [backupKeyId]를 헤더에 적어 어느 기기에서든 비밀번호만으로 복원할 수 있다.
 */
@Serializable
data class BackupEnvelope(
    val type: String = BACKUP_TYPE,
    val backupVersion: Int = CURRENT_BACKUP_VERSION,
    val backupKeyId: String? = null,
    val payloadId: String,
    val createdAtEpochMs: Long,
    val appVersionName: String,
    val appVersionCode: Int,
    val databaseVersion: Int,
    val encryption: BackupEncryptionManifest,
    val payload: BackupEncryptedValue
) {
    companion object {
        const val BACKUP_TYPE = "com.chausoft.bladderdiary.backup"
        const val LEGACY_BACKUP_VERSION = 1
        const val CURRENT_BACKUP_VERSION = 2
    }
}

@Serializable
data class BackupEncryptionManifest(
    val scheme: String = BACKUP_ENCRYPTION_SCHEME,
    val kdf: String = BACKUP_KDF,
    val kdfSalt: String,
    val kdfParams: BackupKdfParams,
    val wrappedBackupDek: BackupEncryptedValue
) {
    companion object {
        const val BACKUP_ENCRYPTION_SCHEME = "BACKUP_AES_GCM_V1"
        const val BACKUP_KDF = "PBKDF2WithHmacSHA256"
    }
}

@Serializable
data class BackupKdfParams(val iterations: Int, val keyLengthBits: Int)

@Serializable
data class BackupEncryptedValue(val nonce: String, val ciphertext: String, val tag: String)

/** 1.0.x가 만든 v1 백업의 복호화된 내용이다. 복원할 때 읽기만 한다. */
@Serializable
data class BackupPlainPayloadV1(
    val exportedAtEpochMs: Long,
    val sourceAppVersionName: String,
    val sourceAppVersionCode: Int,
    val sourceDatabaseVersion: Int,
    val userId: String,
    val records: List<BackupRecordV1>
) {
    fun toV2(): BackupPlainPayloadV2 = BackupPlainPayloadV2(
        exportedAtEpochMs = exportedAtEpochMs,
        sourceAppVersionName = sourceAppVersionName,
        sourceAppVersionCode = sourceAppVersionCode,
        sourceDatabaseVersion = sourceDatabaseVersion,
        records = records
    )
}

/** v2 백업의 복호화된 내용이다. 계정 식별자를 담지 않는다. */
@Serializable
data class BackupPlainPayloadV2(
    val exportedAtEpochMs: Long,
    val sourceAppVersionName: String,
    val sourceAppVersionCode: Int,
    val sourceDatabaseVersion: Int,
    val records: List<BackupRecordV1>
)

@Serializable
data class BackupRecordV1(
    val localId: String,
    val voidedAtEpochMs: Long,
    val localDate: String,
    val isDeleted: Boolean,
    val updatedAtEpochMs: Long,
    val memo: String? = null,
    val volumeMl: Int? = null,
    val urgency: Int? = null,
    val hasIncontinence: Boolean = false,
    val isNocturia: Boolean = false
)

enum class BackupRestoreMode {
    @SerialName("merge")
    MERGE,

    @SerialName("replace")
    REPLACE
}

data class BackupRestoreReport(
    val mode: BackupRestoreMode,
    val restoredCount: Int,
    val replacedExistingCount: Int,
    val keptLocalNewerCount: Int,
    val deletedExistingCount: Int
)

/**
 * 기기에 저장한 백업 키다.
 *
 * [passwordEnvelope]는 [backupKeyId]를 AAD로 묶어 래핑했으므로 둘은 항상 함께 저장하고 함께 바꾼다.
 */
data class StoredBackupDek(
    val dekBytes: ByteArray,
    val passwordEnvelope: BackupEncryptionManifest,
    val backupKeyId: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StoredBackupDek) return false
        return dekBytes.contentEquals(other.dekBytes) &&
            passwordEnvelope == other.passwordEnvelope &&
            backupKeyId == other.backupKeyId
    }

    override fun hashCode(): Int {
        var result = dekBytes.contentHashCode()
        result = 31 * result + passwordEnvelope.hashCode()
        result = 31 * result + backupKeyId.hashCode()
        return result
    }
}

data class BackupEnvelopeCreation(
    val envelopeJson: String,
    val dekBytes: ByteArray,
    val passwordEnvelope: BackupEncryptionManifest,
    val backupKeyId: String
)

data class BackupEnvelopeDecryption(
    val payload: BackupPlainPayloadV2,
    val dekBytes: ByteArray,
    val passwordEnvelope: BackupEncryptionManifest,
    val backupKeyId: String,
    val backupVersion: Int,
    val createdAtEpochMs: Long,
    val appVersionName: String,
    val appVersionCode: Int,
    val databaseVersion: Int
)
