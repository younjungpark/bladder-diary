package com.bladderdiary.app.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bladderdiary.app.core.AppGraph
import com.bladderdiary.app.data.backup.BackupNetworkException

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        logInfo("Automatic backup worker started")
        val result = runCatching { AppGraph.awaitReady() }
            .fold(
                onSuccess = { AppGraph.backupRepository.runAutomaticBackup() },
                onFailure = { error -> kotlin.Result.failure(error) }
            )
        return result.fold(
            onSuccess = {
                logInfo("Automatic backup worker finished successfully")
                Result.success()
            },
            onFailure = { error ->
                if (error is BackupNetworkException) {
                    logWarning("Automatic backup worker will retry", error)
                    Result.retry()
                } else {
                    logWarning("Automatic backup worker failed", error)
                    Result.failure()
                }
            }
        )
    }

    private fun logInfo(message: String) {
        Log.i(TAG, message)
        AppGraph.appendDiagnosticLog(TAG, message)
    }

    private fun logWarning(message: String, error: Throwable) {
        Log.w(TAG, message, error)
        AppGraph.appendDiagnosticLog(TAG, message, error)
    }

    companion object {
        const val WORK_NAME = "google_drive_backup_work"
        private const val TAG = "BackupWorker"
    }
}
