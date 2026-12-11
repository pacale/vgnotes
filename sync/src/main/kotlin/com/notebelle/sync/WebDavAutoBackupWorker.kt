package com.notebelle.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Worker periodico per backup cloud WebDAV: gira esclusivamente su rete Wi-Fi (`UNMETERED`)
 * e con batteria non scarica.
 */
@HiltWorker
class WebDavAutoBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runner: WebDavBackupRunner,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = when (runner.uploadBackupNow(forceEvenIfOff = false)) {
        is WebDavUploadOutcome.Success,
        WebDavUploadOutcome.SkippedNotConfigured,
        -> Result.success()
        is WebDavUploadOutcome.Failed -> Result.retry()
    }

    companion object {
        const val WORK_NAME = "vgnotes-webdav-auto-backup"
    }
}

object WebDavAutoBackupScheduler {
    fun sync(context: Context, intervalDays: Int, hasConfig: Boolean) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!hasConfig || intervalDays <= 0) {
            wm.cancelUniqueWork(WebDavAutoBackupWorker.WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<WebDavAutoBackupWorker>(
            intervalDays.toLong().coerceAtLeast(1L),
            TimeUnit.DAYS,
        )
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(
            WebDavAutoBackupWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}
