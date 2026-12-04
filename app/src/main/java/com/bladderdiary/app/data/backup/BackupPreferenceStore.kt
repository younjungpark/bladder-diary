package com.bladderdiary.app.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bladderdiary.app.data.local.adoptLegacyUserKeys
import com.bladderdiary.app.data.migration.LegacyUserSettings
import com.bladderdiary.app.domain.model.BackupSettingsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.backupPreferenceDataStore by preferencesDataStore(
    name = "backup_preference_store"
)

interface BackupPreferenceDataSource {
    fun observe(): Flow<BackupSettingsState>

    suspend fun read(): BackupSettingsState

    suspend fun setAutoBackupEnabled(isEnabled: Boolean)

    suspend fun markBackupSuccess(completedAtEpochMs: Long)

    suspend fun markBackupFailure(failedAtEpochMs: Long, message: String?)

    suspend fun clear()
}

class BackupPreferenceStore(private val dataStore: DataStore<Preferences>) :
    BackupPreferenceDataSource,
    LegacyUserSettings {
    constructor(context: Context) : this(context.applicationContext.backupPreferenceDataStore)

    override fun observe(): Flow<BackupSettingsState> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toBackupSettingsState() }

    override suspend fun read(): BackupSettingsState =
        dataStore.data.first().toBackupSettingsState()

    override suspend fun setAutoBackupEnabled(isEnabled: Boolean) {
        dataStore.edit { prefs -> prefs[autoEnabledKey] = isEnabled }
    }

    override suspend fun markBackupSuccess(completedAtEpochMs: Long) {
        dataStore.edit { prefs ->
            prefs[connectedKey] = true
            prefs[lastSuccessKey] = completedAtEpochMs
            prefs.remove(lastFailureKey)
            prefs.remove(lastErrorKey)
        }
    }

    override suspend fun markBackupFailure(failedAtEpochMs: Long, message: String?) {
        dataStore.edit { prefs ->
            prefs[lastFailureKey] = failedAtEpochMs
            prefs[lastErrorKey] = message?.take(MAX_ERROR_LENGTH).orEmpty()
        }
    }

    override suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    /** 1.0.x에서 [legacyUserId] 계정에 저장한 백업 설정을 공통 키로 옮긴다. */
    override suspend fun adoptLegacyUser(legacyUserId: String) {
        dataStore.edit { prefs -> prefs.adoptLegacyUserKeys(KEY_NAMES, legacyUserId) }
    }

    private fun Preferences.toBackupSettingsState(): BackupSettingsState = BackupSettingsState(
        isDriveBackupConnected = this[connectedKey] ?: false,
        isAutoBackupEnabled = this[autoEnabledKey] ?: false,
        lastBackupSuccessEpochMs = this[lastSuccessKey],
        lastBackupFailureEpochMs = this[lastFailureKey],
        lastBackupErrorMessage = this[lastErrorKey]?.takeIf { it.isNotBlank() }
    )

    private companion object {
        private const val MAX_ERROR_LENGTH = 240
        private const val DRIVE_CONNECTED = "drive_connected"
        private const val AUTO_ENABLED = "auto_enabled"
        private const val LAST_SUCCESS = "last_success"
        private const val LAST_FAILURE = "last_failure"
        private const val LAST_ERROR = "last_error"
        private val KEY_NAMES = listOf(
            DRIVE_CONNECTED,
            AUTO_ENABLED,
            LAST_SUCCESS,
            LAST_FAILURE,
            LAST_ERROR
        )
        private val connectedKey = booleanPreferencesKey(DRIVE_CONNECTED)
        private val autoEnabledKey = booleanPreferencesKey(AUTO_ENABLED)
        private val lastSuccessKey = longPreferencesKey(LAST_SUCCESS)
        private val lastFailureKey = longPreferencesKey(LAST_FAILURE)
        private val lastErrorKey = stringPreferencesKey(LAST_ERROR)
    }
}
