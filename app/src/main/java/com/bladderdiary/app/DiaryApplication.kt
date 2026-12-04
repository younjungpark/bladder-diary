package com.bladderdiary.app

import android.app.Application
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.bladderdiary.app.core.AppGraph
import com.bladderdiary.app.data.diagnostics.DiagnosticLogStore

class DiaryApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val diagnosticLogStore = DiagnosticLogStore(this)
        logStartup(
            diagnosticLogStore,
            "Application onCreate start version=${BuildConfig.VERSION_NAME} " +
                "code=${BuildConfig.VERSION_CODE}"
        )
        AppGraph.init(this, diagnosticLogStore)

        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    logStartup(diagnosticLogStore, "Process onStop; clearing runtime unlock")
                    AppGraph.lockRepository.clearRuntimeUnlock()
                }
            }
        )
        logStartup(diagnosticLogStore, "Application onCreate complete")
    }

    private fun logStartup(diagnosticLogStore: DiagnosticLogStore, message: String) {
        Log.i(STARTUP_TAG, message)
        diagnosticLogStore.append(STARTUP_TAG, message)
    }

    private companion object {
        private const val STARTUP_TAG = "BladderDiaryStartup"
    }
}
