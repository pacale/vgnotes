package com.notebelle.core.data

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File

@HiltWorker
class PurgeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val organizationRepository: OrganizationRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val cutoff = System.currentTimeMillis() - RETENTION_DAYS * 24L * 60L * 60L * 1000L
        val purgedDocuments = organizationRepository.purge(cutoff)
        purgedDocuments.forEach { id ->
            File(applicationContext.filesDir, "store/documents/$id").deleteRecursively()
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "notebelle-purge-trash"
        private const val RETENTION_DAYS = 30L
    }
}
