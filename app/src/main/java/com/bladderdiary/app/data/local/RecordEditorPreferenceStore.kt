package com.bladderdiary.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.recordEditorPreferenceDataStore by preferencesDataStore(
    name = "record_editor_preference_store"
)

interface RecordEditorPreferenceDataSource {
    fun observeLastUrgency(userId: String): Flow<Int?>

    suspend fun saveLastUrgency(userId: String, urgency: Int)

    suspend fun clearUser(userId: String)
}

class RecordEditorPreferenceStore(private val context: Context) : RecordEditorPreferenceDataSource {
    override fun observeLastUrgency(userId: String): Flow<Int?> =
        context.recordEditorPreferenceDataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { prefs -> prefs[lastUrgencyKey(userId)]?.takeIf { it in 1..5 } }

    override suspend fun saveLastUrgency(userId: String, urgency: Int) {
        if (urgency !in 1..5) return
        context.recordEditorPreferenceDataStore.edit { prefs ->
            prefs[lastUrgencyKey(userId)] = urgency
        }
    }

    override suspend fun clearUser(userId: String) {
        context.recordEditorPreferenceDataStore.edit { prefs ->
            prefs.remove(lastUrgencyKey(userId))
        }
    }

    private fun lastUrgencyKey(userId: String) = intPreferencesKey("last_urgency_$userId")
}
