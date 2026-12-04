package com.bladderdiary.app.data.migration

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.security.KeyStore

/** 1.0.x 세션 저장소에 남은 마지막 계정 식별자를 읽는다. 업데이트 후 첫 DB 마이그레이션에서만 쓴다. */
class LegacySessionReader(private val context: Context) {
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile(SESSION_STORE_NAME) }
        )
    }

    /** Room이 DB를 여는 백그라운드 스레드에서 호출한다. */
    fun readUserIdBlocking(): String? {
        if (!context.preferencesDataStoreFile(SESSION_STORE_NAME).exists()) return null
        return runCatching {
            runBlocking { dataStore.data.first()[stringPreferencesKey("user_id")] }
        }.getOrNull()
    }
}

/** 계정, 동기화, E2EE를 없애면서 더 쓰지 않는 1.0.x 저장소를 지운다. 여러 번 실행해도 된다. */
class LegacyStorageCleaner(private val context: Context) {
    suspend fun clean() = withContext(Dispatchers.IO) {
        LEGACY_DATA_STORE_NAMES.forEach { name ->
            context.preferencesDataStoreFile(name).delete()
        }
        runCatching {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            keyStore.aliases().toList()
                .filter { alias -> alias.startsWith(LEGACY_E2EE_KEY_ALIAS_PREFIX) }
                .forEach(keyStore::deleteEntry)
        }
    }

    private companion object {
        private const val LEGACY_E2EE_KEY_ALIAS_PREFIX = "bladder_diary_e2ee_dek_"
        private val LEGACY_DATA_STORE_NAMES = listOf(
            SESSION_STORE_NAME,
            "e2ee_local_key_store",
            "cloud_sync_preference_store",
            "cloud_data_notice_store"
        )
    }
}

private const val SESSION_STORE_NAME = "session_store"
