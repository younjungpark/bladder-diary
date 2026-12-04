package com.bladderdiary.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bladderdiary.app.data.migration.LegacyUserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.pinDataStore by preferencesDataStore(name = "pin_store")

data class PinStoredState(
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val failedAttempts: Int = 0,
    val lockedUntilEpochMs: Long? = null
)

interface PinStoreDataSource {
    fun observe(): Flow<PinStoredState>
    suspend fun read(): PinStoredState
    suspend fun savePin(pinHash: String, pinSalt: String)
    suspend fun updateFailedAttempts(failedAttempts: Int, lockedUntilEpochMs: Long?)
    suspend fun clearFailedAttempts()
    suspend fun clear()
}

class PinStore(private val dataStore: DataStore<Preferences>) :
    PinStoreDataSource,
    LegacyUserSettings {
    constructor(context: Context) : this(context.applicationContext.pinDataStore)

    override fun observe(): Flow<PinStoredState> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toPinStoredState() }

    override suspend fun read(): PinStoredState = dataStore.data.first().toPinStoredState()

    override suspend fun savePin(pinHash: String, pinSalt: String) {
        dataStore.edit { prefs ->
            prefs[pinHashKey] = pinHash
            prefs[pinSaltKey] = pinSalt
            prefs[failedAttemptsKey] = 0
            prefs.remove(lockedUntilKey)
        }
    }

    override suspend fun updateFailedAttempts(failedAttempts: Int, lockedUntilEpochMs: Long?) {
        dataStore.edit { prefs ->
            prefs[failedAttemptsKey] = failedAttempts
            if (lockedUntilEpochMs == null) {
                prefs.remove(lockedUntilKey)
            } else {
                prefs[lockedUntilKey] = lockedUntilEpochMs
            }
        }
    }

    override suspend fun clearFailedAttempts() {
        dataStore.edit { prefs ->
            prefs[failedAttemptsKey] = 0
            prefs.remove(lockedUntilKey)
        }
    }

    override suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    /** 1.0.x에서 [legacyUserId] 계정에 저장한 PIN을 공통 키로 옮긴다. */
    override suspend fun adoptLegacyUser(legacyUserId: String) {
        dataStore.edit { prefs -> prefs.adoptLegacyUserKeys(KEY_NAMES, legacyUserId) }
    }

    private fun Preferences.toPinStoredState(): PinStoredState = PinStoredState(
        pinHash = this[pinHashKey],
        pinSalt = this[pinSaltKey],
        failedAttempts = this[failedAttemptsKey] ?: 0,
        lockedUntilEpochMs = this[lockedUntilKey]
    )

    private companion object {
        private const val PIN_HASH = "pin_hash"
        private const val PIN_SALT = "pin_salt"
        private const val FAILED_ATTEMPTS = "failed_attempts"
        private const val LOCKED_UNTIL = "locked_until"
        private val KEY_NAMES = listOf(PIN_HASH, PIN_SALT, FAILED_ATTEMPTS, LOCKED_UNTIL)
        private val pinHashKey = stringPreferencesKey(PIN_HASH)
        private val pinSaltKey = stringPreferencesKey(PIN_SALT)
        private val failedAttemptsKey = intPreferencesKey(FAILED_ATTEMPTS)
        private val lockedUntilKey = longPreferencesKey(LOCKED_UNTIL)
    }
}
