package com.bladderdiary.app.data.backup

/**
 * 기기에 저장하는 백업 키 저장소다.
 *
 * 저장된 백업 키([StoredBackupDek])는 자동 백업과 비밀번호 없는 백업 파일 만들기에 쓴다.
 * 예전 계정 식별자는 1.0.x에서 업데이트할 때 한 번 저장하고, v1 백업을 풀 때만 쓴다.
 */
interface BackupDekStore {
    suspend fun load(): StoredBackupDek?

    suspend fun save(storedBackupDek: StoredBackupDek)

    suspend fun loadLegacyBackupKeyId(): String?

    suspend fun saveLegacyBackupKeyId(backupKeyId: String)

    suspend fun clear()
}
