package com.notebelle.core.data.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class AutoBackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runner: AutoBackupRunner,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = when (runner.runBackup(forceEvenIfOff = false)) {
        is AutoBackupOutcome.Success,
        AutoBackupOutcome.SkippedNotConfigured,
        -> Result.success()
        is AutoBackupOutcome.Failed -> Result.retry()
    }

    companion object {
        const val WORK_NAME = "vgnotes-auto-backup"
    }
}

object AutoBackupScheduler {
    fun sync(context: Context, intervalDays: Int, hasFolder: Boolean) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!hasFolder || intervalDays <= 0) {
            wm.cancelUniqueWork(AutoBackupWorker.WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(
            intervalDays.toLong().coerceAtLeast(1L),
            TimeUnit.DAYS,
        )
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(
            AutoBackupWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}
