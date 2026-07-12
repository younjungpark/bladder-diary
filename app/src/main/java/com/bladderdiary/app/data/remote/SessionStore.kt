package com.bladderdiary.app.data.remote

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bladderdiary.app.domain.model.UserSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore by preferencesDataStore(name = "session_store")

class SessionStore(private val context: Context) {
    private val userIdKey = stringPreferencesKey("user_id")
    private val accessTokenKey = stringPreferencesKey("access_token")
    private val refreshTokenKey = stringPreferencesKey("refresh_token")
    private val emailKey = stringPreferencesKey("email")
    private val providerKey = stringPreferencesKey("provider")
    private val pendingOAuthProviderKey = stringPreferencesKey("pending_oauth_provider")

    val sessionFlow: Flow<UserSession?> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toSession() }

    suspend fun save(session: UserSession) {
        context.dataStore.edit { prefs ->
            val email = session.email?.trim()?.takeIf { it.isNotEmpty() }
            val provider = session.provider
                ?.trim()
                ?.lowercase()
                ?.takeIf { it.isNotEmpty() }

            prefs[userIdKey] = session.userId
            prefs[accessTokenKey] = session.accessToken
            prefs[refreshTokenKey] = session.refreshToken
            if (email == null) {
                prefs.remove(emailKey)
            } else {
                prefs[emailKey] = email
            }
            if (provider == null) {
                prefs.remove(providerKey)
            } else {
                prefs[providerKey] = provider
            }
        }
    }

    suspend fun clear() {
        context.dataStore.edit { prefs ->
            prefs.remove(userIdKey)
            prefs.remove(accessTokenKey)
            prefs.remove(refreshTokenKey)
            prefs.remove(emailKey)
            prefs.remove(providerKey)
            prefs.remove(pendingOAuthProviderKey)
        }
    }

    suspend fun clearAll() {
        context.dataStore.edit { prefs ->
            prefs.clear()
        }
    }

    suspend fun savePendingOAuthProvider(provider: String) {
        context.dataStore.edit { prefs ->
            prefs[pendingOAuthProviderKey] = provider
        }
    }

    suspend fun getPendingOAuthProvider(): String? =
        context.dataStore.data.first()[pendingOAuthProviderKey]

    suspend fun clearPendingOAuthProvider() {
        context.dataStore.edit { prefs ->
            prefs.remove(pendingOAuthProviderKey)
        }
    }

    private fun Preferences.toSession(): UserSession? {
        val userId = this[userIdKey] ?: return null
        val accessToken = this[accessTokenKey] ?: return null
        val refreshToken = this[refreshTokenKey] ?: return null
        return UserSession(
            userId = userId,
            accessToken = accessToken,
            refreshToken = refreshToken,
            email = this[emailKey],
            provider = this[providerKey]
        )
    }
}
