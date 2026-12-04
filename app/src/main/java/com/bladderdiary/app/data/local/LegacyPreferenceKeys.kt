package com.bladderdiary.app.data.local

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * 1.0.x에서 계정별로 저장한 키(`<기본 이름>_<userId>`)를 공통 키(`<기본 이름>`)로 옮긴다.
 *
 * [legacyUserId]의 값만 공통 키로 복사하고, 다른 계정의 값을 포함한 계정별 키는 모두 지운다.
 */
internal fun MutablePreferences.adoptLegacyUserKeys(
    baseNames: Collection<String>,
    legacyUserId: String
) {
    asMap().forEach { (key, value) ->
        val baseName = baseNames.firstOrNull { key.name.startsWith("${it}_") } ?: return@forEach
        if (key.name == "${baseName}_$legacyUserId") {
            putUntyped(baseName, value)
        }
        remove(key)
    }
}

private fun MutablePreferences.putUntyped(name: String, value: Any) {
    when (value) {
        is String -> this[stringPreferencesKey(name)] = value
        is Int -> this[intPreferencesKey(name)] = value
        is Long -> this[longPreferencesKey(name)] = value
        is Boolean -> this[booleanPreferencesKey(name)] = value
        is Float -> this[floatPreferencesKey(name)] = value
        is Double -> this[doublePreferencesKey(name)] = value
    }
}
