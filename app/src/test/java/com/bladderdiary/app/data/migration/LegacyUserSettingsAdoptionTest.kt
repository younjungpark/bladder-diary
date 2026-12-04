package com.bladderdiary.app.data.migration

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.bladderdiary.app.data.backup.AndroidBackupDekStore
import com.bladderdiary.app.data.backup.BackupJson
import com.bladderdiary.app.data.backup.BackupLocalKeyWrapper
import com.bladderdiary.app.data.backup.BackupPreferenceStore
import com.bladderdiary.app.data.backup.BackupRecordV1
import com.bladderdiary.app.data.backup.LegacyV1BackupFixture
import com.bladderdiary.app.data.local.PinStore
import com.bladderdiary.app.data.local.RecordEditorPreferenceStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.0.x 계정별 설정 키를 공통 키로 옮기는 동작을 실제 DataStore 파일로 확인한다.
 *
 * DataStore는 자체 IO 스코프에서 파일을 읽고 쓰므로, 가상 시간을 쓰는 `runTest` 대신 `runBlocking`을 쓴다.
 */
class LegacyUserSettingsAdoptionTest {
    private val dataStores = TestPreferenceDataStore()

    @After
    fun tearDown() = dataStores.close()

    @Test
    fun `PIN은 고른 계정 값만 공통 키로 옮기고 다른 계정 값은 지운다`() = runBlocking {
        val dataStore = dataStores.create()
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("pin_hash_user-a")] = "hash-a"
            prefs[stringPreferencesKey("pin_salt_user-a")] = "salt-a"
            prefs[intPreferencesKey("failed_attempts_user-a")] = 2
            prefs[stringPreferencesKey("pin_hash_user-b")] = "hash-b"
            prefs[stringPreferencesKey("pin_salt_user-b")] = "salt-b"
        }
        val store = PinStore(dataStore)

        store.adoptLegacyUser("user-a")
        store.adoptLegacyUser("user-a")

        val state = store.read()
        assertEquals("hash-a", state.pinHash)
        assertEquals("salt-a", state.pinSalt)
        assertEquals(2, state.failedAttempts)
        assertEquals(setOf("pin_hash", "pin_salt", "failed_attempts"), dataStore.keyNames())
    }

    @Test
    fun `백업 설정은 고른 계정의 자동 백업과 마지막 결과를 옮긴다`() = runBlocking {
        val dataStore = dataStores.create()
        dataStore.edit { prefs ->
            prefs[booleanPreferencesKey("drive_connected_user-a")] = true
            prefs[booleanPreferencesKey("auto_enabled_user-a")] = true
            prefs[longPreferencesKey("last_success_user-a")] = 1_000L
            prefs[booleanPreferencesKey("auto_enabled_user-b")] = false
            prefs[stringPreferencesKey("last_error_user-b")] = "예전 오류"
        }
        val store = BackupPreferenceStore(dataStore)

        store.adoptLegacyUser("user-a")

        val state = store.read()
        assertTrue(state.isDriveBackupConnected)
        assertTrue(state.isAutoBackupEnabled)
        assertEquals(1_000L, state.lastBackupSuccessEpochMs)
        assertNull(state.lastBackupErrorMessage)
        assertEquals(setOf("drive_connected", "auto_enabled", "last_success"), dataStore.keyNames())
    }

    @Test
    fun `기록 입력 기본 절박감을 옮긴다`() = runBlocking {
        val dataStore = dataStores.create()
        dataStore.edit { prefs ->
            prefs[intPreferencesKey("last_urgency_user-a")] = 4
            prefs[intPreferencesKey("last_urgency_user-b")] = 1
        }
        val store = RecordEditorPreferenceStore(dataStore)

        store.adoptLegacyUser("user-a")

        assertEquals(4, store.observeLastUrgency().first())
        assertEquals(setOf("last_urgency"), dataStore.keyNames())
    }

    @Test
    fun `백업 키는 계정 식별자를 백업 키 식별자로 삼아 옮기고 예전 키 별칭은 지운다`() = runBlocking {
        val legacy = LegacyV1BackupFixture.create(
            userId = "user-a",
            passphrase = "backup-secret",
            records = emptyList<BackupRecordV1>()
        )
        val passwordEnvelopeJson = BackupJson.parseToJsonElement(legacy.envelopeJson)
            .jsonObject.getValue("encryption").toString()
        val keyWrapper = FakeKeyWrapper()
        val dataStore = dataStores.create()
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("backup_local_wrapped_dek_user-a")] =
                keyWrapper.wrap("bladder_diary_backup_dek_user-a", legacy.dekBytes)
            prefs[stringPreferencesKey("backup_password_envelope_user-a")] = passwordEnvelopeJson
            prefs[stringPreferencesKey("backup_local_wrapped_dek_user-b")] =
                keyWrapper.wrap("bladder_diary_backup_dek_user-b", ByteArray(32))
            prefs[stringPreferencesKey("backup_password_envelope_user-b")] = passwordEnvelopeJson
        }
        val store = AndroidBackupDekStore(dataStore, keyWrapper)

        store.adoptLegacyUser("user-a")
        store.adoptLegacyUser("user-a")

        val stored = store.load()!!
        assertEquals(legacy.dekBytes.toList(), stored.dekBytes.toList())
        assertEquals("user-a", stored.backupKeyId)
        assertEquals("user-a", store.loadLegacyBackupKeyId())
        assertEquals(listOf("bladder_diary_backup_dek"), keyWrapper.aliases())
        assertFalse(dataStore.keyNames().any { it.endsWith("_user-a") || it.endsWith("_user-b") })
    }

    @Test
    fun `예전 백업 키가 없어도 v1 복원을 위해 예전 계정 식별자는 남긴다`() = runBlocking {
        val store = AndroidBackupDekStore(dataStores.create(), FakeKeyWrapper())

        store.adoptLegacyUser("user-a")

        assertNull(store.load())
        assertEquals("user-a", store.loadLegacyBackupKeyId())
    }

    private suspend fun androidx.datastore.core.DataStore<Preferences>.keyNames(): Set<String> =
        data.first().asMap().keys.map { it.name }.toSet()
}

/** Android Keystore 대신 별칭별 평문을 메모리에 두는 테스트용 래퍼다. */
private class FakeKeyWrapper : BackupLocalKeyWrapper {
    private val keys = linkedMapOf<String, ByteArray>()

    override fun wrap(alias: String, plainBytes: ByteArray): String {
        keys[alias] = plainBytes.copyOf()
        return "wrapped:$alias"
    }

    override fun unwrap(alias: String, wrapped: String): ByteArray {
        require(wrapped == "wrapped:$alias") { "다른 별칭으로 감싼 키입니다." }
        return keys[alias]?.copyOf() ?: throw IllegalStateException("키가 없습니다.")
    }

    override fun delete(alias: String) {
        keys.remove(alias)
    }

    override fun aliases(): List<String> = keys.keys.toList()
}
