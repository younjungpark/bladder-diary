package com.bladderdiary.app.data.migration

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.nio.file.Files

/** 테스트마다 임시 파일을 쓰는 실제 Preferences DataStore를 만든다. */
internal class TestPreferenceDataStore : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val directory: File = Files.createTempDirectory("datastore-test").toFile()
    private var index = 0

    fun create(): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) {
        File(directory, "store-${index++}.preferences_pb")
    }

    override fun close() {
        scope.cancel()
        directory.deleteRecursively()
    }
}
