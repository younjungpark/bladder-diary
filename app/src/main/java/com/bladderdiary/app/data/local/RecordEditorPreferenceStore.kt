package com.bladderdiary.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bladderdiary.app.data.migration.LegacyUserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.recordEditorPreferenceDataStore by preferencesDataStore(
    name = "record_editor_preference_store"
)

interface RecordEditorPreferenceDataSource {
    fun observeLastUrgency(): Flow<Int?>

    suspend fun saveLastUrgency(urgency: Int)

    suspend fun clear()
}

class RecordEditorPreferenceStore(private val dataStore: DataStore<Preferences>) :
    RecordEditorPreferenceDataSource,
    LegacyUserSettings {
    constructor(context: Context) : this(context.applicationContext.recordEditorPreferenceDataStore)

    override fun observeLastUrgency(): Flow<Int?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs[lastUrgencyKey]?.takeIf { it in 1..5 } }

    override suspend fun saveLastUrgency(urgency: Int) {
        if (urgency !in 1..5) return
        dataStore.edit { prefs -> prefs[lastUrgencyKey] = urgency }
    }

    override suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    /** 1.0.x에서 [legacyUserId] 계정에 저장한 기록 입력 기본값을 공통 키로 옮긴다. */
    override suspend fun adoptLegacyUser(legacyUserId: String) {
        dataStore.edit { prefs -> prefs.adoptLegacyUserKeys(listOf(LAST_URGENCY), legacyUserId) }
    }

    private companion object {
        private const val LAST_URGENCY = "last_urgency"
        private val lastUrgencyKey = intPreferencesKey(LAST_URGENCY)
    }
}
