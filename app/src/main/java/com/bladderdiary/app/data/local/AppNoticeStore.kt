package com.bladderdiary.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.appNoticeDataStore by preferencesDataStore(name = "app_notice_store")

/** 최초 실행 안내와 업데이트 후 새 백업 안내를 봤는지 저장한다. */
class AppNoticeStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.appNoticeDataStore)

    private val preferences: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    /** 현재 버전의 최초 실행 안내를 확인했는지 알려 준다. 처음 읽기 전에는 값을 내보내지 않는다. */
    val isFirstRunNoticeAcknowledgedFlow: Flow<Boolean> = preferences.map { prefs ->
        prefs[acknowledgedVersionKey] == CURRENT_FIRST_RUN_NOTICE_VERSION
    }

    val isBackupRefreshNoticePendingFlow: Flow<Boolean> = preferences.map { prefs ->
        prefs[backupRefreshNoticePendingKey] ?: false
    }

    suspend fun acknowledgeFirstRunNotice() {
        dataStore.edit { prefs ->
            prefs[acknowledgedVersionKey] = CURRENT_FIRST_RUN_NOTICE_VERSION
        }
    }

    suspend fun markBackupRefreshNoticePending() {
        dataStore.edit { prefs -> prefs[backupRefreshNoticePendingKey] = true }
    }

    suspend fun dismissBackupRefreshNotice() {
        dataStore.edit { prefs -> prefs.remove(backupRefreshNoticePendingKey) }
    }

    suspend fun clear() {
        dataStore.edit { prefs -> prefs.clear() }
    }

    private companion object {
        /** 안내 문구를 바꾸면 올린다. 올리면 모든 사용자에게 안내를 다시 보여 준다. */
        private const val CURRENT_FIRST_RUN_NOTICE_VERSION = 2
        private val acknowledgedVersionKey = intPreferencesKey("first_run_notice_version")
        private val backupRefreshNoticePendingKey =
            booleanPreferencesKey("backup_refresh_notice_pending")
    }
}
