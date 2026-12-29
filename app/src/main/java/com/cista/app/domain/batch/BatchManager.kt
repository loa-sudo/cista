package com.cista.app.domain.batch

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.cista.app.data.local.BatchDao
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchJobEntity
import com.cista.app.data.local.BatchJobItemEntity
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.MediaDao
import com.cista.app.data.local.SyncState
import com.cista.app.data.local.TelegramConfig
import java.util.UUID
import java.util.concurrent.TimeUnit

class BatchManager(
    private val context: Context,
    private val batchDao: BatchDao,
    private val mediaDao: MediaDao
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    suspend fun startPlannedBatch(
        title: String,
        criteria: BatchSelectionCriteria,
        planned: PlannedBatch,
        isAutoScheduled: Boolean = false
    ): String {
        require(planned.selectedItems.isNotEmpty()) { "No hay elementos seleccionados para este lote." }

        val now = System.currentTimeMillis()
        val jobId = UUID.randomUUID().toString()
        val job = BatchJobEntity(
            id = jobId,
            title = title,
            direction = criteria.direction,
            status = BatchStatus.RUNNING,
            sortOrder = criteria.sortOrder,
            wifiOnly = criteria.wifiOnly,
            maxFiles = criteria.maxFilesInBatch,
            maxTotalBytes = criteria.maxTotalBatchBytes,
            totalItems = planned.selectedItems.size,
            totalBytes = planned.totalBytes,
            statusMessage = "En cola (${planned.selectedItems.size} elementos)…",
            isAutoScheduled = isAutoScheduled,
            createdAt = now,
            updatedAt = now
        )
        val jobItems = planned.selectedItems.mapIndexed { idx, media ->
            BatchJobItemEntity(
                jobId = jobId,
                mediaId = media.id,
                orderIndex = idx,
                state = "PENDING"
            )
        }

        batchDao.upsertJob(job)
        batchDao.upsertItems(jobItems)

        if (criteria.direction == BatchDirection.UPLOAD) {
            for (media in planned.selectedItems) {
                mediaDao.updateSyncState(media.id, SyncState.QUEUED, null)
            }
        }

        enqueueWorker(jobId, criteria.wifiOnly)
        return jobId
    }

    suspend fun pauseBatch(jobId: String) {
        batchDao.updateJobStatus(
            jobId = jobId,
            status = BatchStatus.PAUSED,
            message = "Pausado por el usuario. Retomará exactamente donde quedó al reanudar.",
            updatedAt = System.currentTimeMillis()
        )
        workManager.cancelUniqueWork(uniqueWorkName(jobId))
    }

    suspend fun resumeBatch(jobId: String) {
        val job = batchDao.getJob(jobId) ?: return
        batchDao.updateJobStatus(
            jobId = jobId,
            status = BatchStatus.RUNNING,
            message = "Retomando lote exactamente donde quedó…",
            updatedAt = System.currentTimeMillis()
        )
        enqueueWorker(jobId, job.wifiOnly)
    }

    suspend fun cancelBatch(jobId: String) {
        val items = batchDao.getItemsForJob(jobId)
        for (item in items) {
            if (item.state == "PENDING" || item.state == "RUNNING") {
                val media = mediaDao.getById(item.mediaId)
                if (media != null && media.syncState == SyncState.QUEUED) {
                    mediaDao.updateSyncState(media.id, SyncState.LOCAL_ONLY, null)
                }
            }
        }
        batchDao.updateJobStatus(
            jobId = jobId,
            status = BatchStatus.CANCELLED,
            message = "Lote cancelado. Los archivos ya respaldados permanecen seguros en Telegram.",
            updatedAt = System.currentTimeMillis()
        )
        workManager.cancelUniqueWork(uniqueWorkName(jobId))
    }

    /**
     * Configures periodic background schedule checking (every 30 minutes) honoring
     * Wi-Fi only and Charging only constraints.
     */
    fun configureAutoBackup(config: TelegramConfig) {
        if (config.autoBackupWifiEnabled) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(
                    if (config.autoBackupWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                )
                .setRequiresCharging(config.autoBackupChargingOnly)
                .setRequiresBatteryNotLow(!config.autoBackupChargingOnly)
                .build()
            val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                AUTO_BACKUP_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        } else {
            workManager.cancelUniqueWork(AUTO_BACKUP_WORK_NAME)
        }
    }

    private fun enqueueWorker(jobId: String, wifiOnly: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val data = Data.Builder()
            .putString(BatchTransferWorker.KEY_JOB_ID, jobId)
            .build()
        val request = OneTimeWorkRequestBuilder<BatchTransferWorker>()
            .setConstraints(constraints)
            .setInputData(data)
            .build()
        workManager.enqueueUniqueWork(
            uniqueWorkName(jobId),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun uniqueWorkName(jobId: String) = "cista_batch_$jobId"

    companion object {
        private const val AUTO_BACKUP_WORK_NAME = "cista_auto_backup_schedule"
    }
}
