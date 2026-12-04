package com.bladderdiary.app.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bladderdiary.app.data.migration.LegacyUserSettings
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.IOException

private val Context.backupDekStoreDataStore by preferencesDataStore(
    name = "backup_dek_store"
)

class AndroidBackupDekStore(
    private val dataStore: DataStore<Preferences>,
    private val keyWrapper: BackupLocalKeyWrapper
) : BackupDekStore,
    LegacyUserSettings {
    constructor(context: Context) : this(
        dataStore = context.applicationContext.backupDekStoreDataStore,
        keyWrapper = AndroidKeystoreBackupKeyWrapper()
    )

    override suspend fun save(storedBackupDek: StoredBackupDek) {
        val locallyWrappedDek = keyWrapper.wrap(KEY_ALIAS, storedBackupDek.dekBytes)
        dataStore.edit { prefs ->
            prefs[localWrappedDekKey] = locallyWrappedDek
            prefs[passwordEnvelopeKey] = BackupJson.encodeToString(
                storedBackupDek.passwordEnvelope
            )
            prefs[backupKeyIdKey] = storedBackupDek.backupKeyId
        }
    }

    override suspend fun load(): StoredBackupDek? {
        val prefs = readPreferences()
        val locallyWrappedDek = prefs[localWrappedDekKey] ?: return null
        val passwordEnvelopeJson = prefs[passwordEnvelopeKey] ?: return null
        val backupKeyId = prefs[backupKeyIdKey] ?: return null
        return runCatching {
            StoredBackupDek(
                dekBytes = keyWrapper.unwrap(KEY_ALIAS, locallyWrappedDek),
                passwordEnvelope = BackupJson.decodeFromString(passwordEnvelopeJson),
                backupKeyId = backupKeyId
            )
        }.getOrElse {
            clearStoredKey()
            null
        }
    }

    override suspend fun loadLegacyBackupKeyId(): String? = readPreferences()[legacyBackupKeyIdKey]

    override suspend fun saveLegacyBackupKeyId(backupKeyId: String) {
        dataStore.edit { prefs -> prefs[legacyBackupKeyIdKey] = backupKeyId }
    }

    override suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
        keyWrapper.delete(KEY_ALIAS)
    }

    /**
     * 1.0.x에서 [legacyUserId] 계정에 저장한 백업 키를 공통 키로 옮긴다.
     *
     * 예전 백업 키는 계정 식별자를 AAD로 묶어 래핑했으므로, 백업 키 식별자는 그 계정 식별자를 쓴다.
     * 백업 키가 없어도 v1 백업을 풀 수 있게 예전 계정 식별자는 따로 남긴다.
     * 다른 계정의 백업 키는 모두 지운다.
     */
    override suspend fun adoptLegacyUser(legacyUserId: String) {
        val prefs = readPreferences()
        val legacyWrappedDek = prefs[legacyWrappedDekKey(legacyUserId)]
        val legacyPasswordEnvelope = prefs[legacyPasswordEnvelopeKey(legacyUserId)]
        val adoptedKey = if (legacyWrappedDek != null && legacyPasswordEnvelope != null) {
            runCatching {
                StoredBackupDek(
                    dekBytes = keyWrapper.unwrap(legacyKeyAlias(legacyUserId), legacyWrappedDek),
                    passwordEnvelope = BackupJson.decodeFromString(legacyPasswordEnvelope),
                    backupKeyId = legacyUserId
                )
            }.getOrNull()
        } else {
            null
        }
        if (adoptedKey != null) {
            save(adoptedKey)
        }
        dataStore.edit { editable ->
            editable[legacyBackupKeyIdKey] = legacyUserId
            editable.asMap().keys
                .filter { key ->
                    key.name.startsWith("${LOCAL_WRAPPED_DEK}_") ||
                        key.name.startsWith("${PASSWORD_ENVELOPE}_")
                }
                .forEach { key -> editable.remove(key) }
        }
        keyWrapper.aliases()
            .filter { alias -> alias.startsWith("${KEY_ALIAS}_") }
            .forEach(keyWrapper::delete)
    }

    private suspend fun clearStoredKey() {
        dataStore.edit { prefs ->
            prefs.remove(localWrappedDekKey)
            prefs.remove(passwordEnvelopeKey)
            prefs.remove(backupKeyIdKey)
        }
        keyWrapper.delete(KEY_ALIAS)
    }

    private suspend fun readPreferences(): Preferences = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .first()

    private fun legacyKeyAlias(userId: String): String = "${KEY_ALIAS}_$userId"

    private fun legacyWrappedDekKey(userId: String) =
        stringPreferencesKey("${LOCAL_WRAPPED_DEK}_$userId")

    private fun legacyPasswordEnvelopeKey(userId: String) =
        stringPreferencesKey("${PASSWORD_ENVELOPE}_$userId")

    private companion object {
        private const val KEY_ALIAS = "bladder_diary_backup_dek"
        private const val LOCAL_WRAPPED_DEK = "backup_local_wrapped_dek"
        private const val PASSWORD_ENVELOPE = "backup_password_envelope"
        private val localWrappedDekKey = stringPreferencesKey(LOCAL_WRAPPED_DEK)
        private val passwordEnvelopeKey = stringPreferencesKey(PASSWORD_ENVELOPE)
        private val backupKeyIdKey = stringPreferencesKey("backup_key_id")
        private val legacyBackupKeyIdKey = stringPreferencesKey("legacy_backup_key_id")
    }
}
