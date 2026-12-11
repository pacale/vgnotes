package com.notebelle.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.notebelle.core.data.AppPreferences
import com.notebelle.core.data.PurgeWorker
import com.notebelle.core.data.backup.AutoBackupScheduler
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltAndroidApp
class NoteBelleApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var prefs: AppPreferences

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // M8 cold-start: sposta sia JLatexMathAndroid.init che WorkManager fuori dal main thread.
        appScope.launch {
            com.notebelle.export.LatexFormulaRenderer.init(this@NoteBelleApp)
            WorkManager.getInstance(this@NoteBelleApp).enqueueUniquePeriodicWork(
                PurgeWorker.WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PurgeWorker>(24, TimeUnit.HOURS).build(),
            )
            val folderUri = prefs.autoBackupFolderUri.first()
            val intervalDays = prefs.autoBackupIntervalDays.first()
            AutoBackupScheduler.sync(this@NoteBelleApp, intervalDays, folderUri.isNotBlank())
            val webDavUrl = prefs.webDavUrl.first()
            val webDavDays = prefs.webDavAutoIntervalDays.first()
            com.notebelle.sync.WebDavAutoBackupScheduler.sync(this@NoteBelleApp, webDavDays, webDavUrl.isNotBlank())
        }
    }
}
