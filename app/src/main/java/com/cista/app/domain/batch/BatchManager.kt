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
import com.cista.app.data.local.BatchSessionDao
import com.cista.app.data.local.BatchSessionEntity
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.MediaDao
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.SyncState
import com.cista.app.data.local.TelegramConfig
import java.util.UUID
import java.util.concurrent.TimeUnit

class BatchManager(
    private val context: Context,
    private val batchDao: BatchDao,
    private val batchSessionDao: BatchSessionDao,
    private val mediaDao: MediaDao
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    suspend fun startPlannedBatch(
        title: String,
        criteria: BatchSelectionCriteria,
        planned: PlannedBatch,
        isAutoScheduled: Boolean = false,
        chargingOnly: Boolean = false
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
            updatedAt = now,
            sessionId = null,
            batchIndex = 1,
            totalBatchesInSession = 1,
            chargingOnly = chargingOnly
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
            mediaDao.updateSyncStateBatch(planned.selectedItems.map { it.id }, SyncState.QUEUED, null)
        }

        enqueueJobOnSerializedQueue(jobId, criteria.wifiOnly, chargingOnly)
        return jobId
    }

    /**
     * Partitions an entire device folder, virtual album, or filter selection into sequential
     * sub-batches backed by a single persistent [BatchSessionEntity] on WorkManager's serialized
     * [UNIQUE_TRANSFER_QUEUE].
     */
    suspend fun startFullAlbumSession(
        title: String,
        allMedia: List<MediaItemEntity>,
        criteria: BatchSelectionCriteria,
        chargingOnly: Boolean = false,
        isAutoScheduled: Boolean = false,
        subBatchMaxFiles: Int = BatchPlanner.DEFAULT_SUB_BATCH_MAX_FILES,
        subBatchMaxBytes: Long = BatchPlanner.DEFAULT_SUB_BATCH_MAX_BYTES
    ): BatchSessionEntity? {
        val subBatches = BatchPlanner.planAllBatches(
            allMedia = allMedia,
            criteria = criteria,
            subBatchMaxFiles = subBatchMaxFiles,
            subBatchMaxBytes = subBatchMaxBytes
        )
        if (subBatches.isEmpty()) return null

        val now = System.currentTimeMillis()
        val sessionId = UUID.randomUUID().toString()
        val totalItems = subBatches.sumOf { it.selectedItems.size }
        val totalBytes = subBatches.sumOf { it.totalBytes }
        val totalBatches = subBatches.size

        val session = BatchSessionEntity(
            id = sessionId,
            title = title,
            direction = criteria.direction,
            status = BatchSessionStatus.RUNNING,
            totalBatches = totalBatches,
            completedBatches = 0,
            totalItems = totalItems,
            completedItems = 0,
            failedItems = 0,
            totalBytes = totalBytes,
            transferredBytes = 0L,
            wifiOnly = criteria.wifiOnly,
            chargingOnly = chargingOnly,
            createdAt = now,
            updatedAt = now
        )
        batchSessionDao.upsert(session)

        val jobs = mutableListOf<BatchJobEntity>()
        val allJobItems = mutableListOf<BatchJobItemEntity>()
        val allMediaIds = mutableListOf<String>()

        subBatches.forEachIndexed { idx, batch ->
            val jobId = UUID.randomUUID().toString()
            val batchIndex = idx + 1
            jobs.add(
                BatchJobEntity(
                    id = jobId,
                    title = if (totalBatches == 1) title else "$title · Lote $batchIndex/$totalBatches",
                    direction = criteria.direction,
                    status = if (idx == 0) BatchStatus.RUNNING else BatchStatus.IDLE,
                    sortOrder = criteria.sortOrder,
                    wifiOnly = criteria.wifiOnly,
                    maxFiles = subBatchMaxFiles,
                    maxTotalBytes = subBatchMaxBytes,
                    totalItems = batch.selectedItems.size,
                    totalBytes = batch.totalBytes,
                    statusMessage = if (idx == 0) "Iniciando lote $batchIndex/$totalBatches…" else "Esperando lote anterior…",
                    isAutoScheduled = isAutoScheduled,
                    createdAt = now + idx,
                    updatedAt = now,
                    sessionId = sessionId,
                    batchIndex = batchIndex,
                    totalBatchesInSession = totalBatches,
                    chargingOnly = chargingOnly
                )
            )
            batch.selectedItems.forEachIndexed { itemIdx, media ->
                allJobItems.add(
                    BatchJobItemEntity(
                        jobId = jobId,
                        mediaId = media.id,
                        orderIndex = itemIdx,
                        state = "PENDING"
                    )
                )
                allMediaIds.add(media.id)
            }
        }

        batchDao.upsertJobs(jobs)
        batchDao.upsertItems(allJobItems)

        if (criteria.direction == BatchDirection.UPLOAD) {
            mediaDao.updateSyncStateBatch(allMediaIds, SyncState.QUEUED, null)
        }

        enqueueJobOnSerializedQueue(jobs.first().id, criteria.wifiOnly, chargingOnly)
        return session
    }

    suspend fun pauseBatch(jobId: String) {
        val job = batchDao.getJob(jobId)
        if (job?.sessionId != null) {
            pauseSession(job.sessionId)
            return
        }
        batchDao.updateJobStatus(
            jobId = jobId,
            status = BatchStatus.PAUSED,
            message = "Pausado por el usuario. Retomará exactamente donde quedó al reanudar.",
            updatedAt = System.currentTimeMillis()
        )
        workManager.cancelUniqueWork(UNIQUE_TRANSFER_QUEUE)
    }

    suspend fun resumeBatch(jobId: String) {
        val job = batchDao.getJob(jobId) ?: return
        if (job.sessionId != null) {
            resumeSession(job.sessionId)
            return
        }
        batchDao.updateJobStatus(
            jobId = jobId,
            status = BatchStatus.RUNNING,
            message = "Retomando lote exactamente donde quedó…",
            updatedAt = System.currentTimeMillis()
        )
        enqueueJobOnSerializedQueue(jobId, job.wifiOnly, job.chargingOnly)
    }

    suspend fun cancelBatch(jobId: String) {
        val job = batchDao.getJob(jobId)
        if (job?.sessionId != null) {
            cancelSession(job.sessionId)
            return
        }
        val pendingIds = batchDao.getItemsForJob(jobId)
            .filter { it.state == "PENDING" || it.state == "RUNNING" }
            .map { it.mediaId }
        if (pendingIds.isNotEmpty()) {
            mediaDao.updateSyncStateIfCurrentBatch(
                ids = pendingIds,
                expectedState = SyncState.QUEUED,
                newState = SyncState.LOCAL_ONLY,
                error = null
            )
        }
        batchDao.updateJobStatus(
            jobId = jobId,
            status = BatchStatus.CANCELLED,
            message = "Lote cancelado. Los archivos ya respaldados permanecen seguros en Telegram.",
            updatedAt = System.currentTimeMillis()
        )
        workManager.cancelUniqueWork(UNIQUE_TRANSFER_QUEUE)
    }

    suspend fun pauseSession(sessionId: String) {
        val now = System.currentTimeMillis()
        batchSessionDao.updateStatus(sessionId, BatchSessionStatus.PAUSED, now)
        batchDao.updateJobsStatusForSession(
            sessionId = sessionId,
            fromStatuses = listOf(BatchStatus.RUNNING),
            newStatus = BatchStatus.PAUSED,
            message = "Sesión en pausa. Retomará exactamente donde quedó.",
            updatedAt = now
        )
        workManager.cancelUniqueWork(UNIQUE_TRANSFER_QUEUE)
    }

    suspend fun resumeSession(sessionId: String) {
        val session = batchSessionDao.getSession(sessionId) ?: return
        val jobs = batchDao.getJobsForSession(sessionId)
        val nextJob = jobs.firstOrNull {
            it.status == BatchStatus.PAUSED || it.status == BatchStatus.RUNNING || it.status == BatchStatus.IDLE
        } ?: return

        val now = System.currentTimeMillis()
        batchSessionDao.updateStatus(sessionId, BatchSessionStatus.RUNNING, now)
        batchDao.updateJobStatus(
            jobId = nextJob.id,
            status = BatchStatus.RUNNING,
            message = "Retomando lote ${nextJob.batchIndex}/${nextJob.totalBatchesInSession}…",
            updatedAt = now
        )
        enqueueJobOnSerializedQueue(nextJob.id, session.wifiOnly, session.chargingOnly)
    }

    suspend fun cancelSession(sessionId: String) {
        val now = System.currentTimeMillis()
        val pendingMediaIds = batchDao.getPendingOrRunningMediaIdsForSession(sessionId)
        if (pendingMediaIds.isNotEmpty()) {
            mediaDao.updateSyncStateIfCurrentBatch(
                ids = pendingMediaIds,
                expectedState = SyncState.QUEUED,
                newState = SyncState.LOCAL_ONLY,
                error = null
            )
        }
        batchDao.updateJobsStatusForSession(
            sessionId = sessionId,
            fromStatuses = listOf(BatchStatus.IDLE, BatchStatus.RUNNING, BatchStatus.PAUSED),
            newStatus = BatchStatus.CANCELLED,
            message = "Sesión cancelada. Los archivos ya respaldados siguen seguros en Telegram.",
            updatedAt = now
        )
        batchSessionDao.updateStatus(sessionId, BatchSessionStatus.CANCELLED, now)
        workManager.cancelUniqueWork(UNIQUE_TRANSFER_QUEUE)
    }

    suspend fun retryFailedInSession(sessionId: String) {
        val session = batchSessionDao.getSession(sessionId) ?: return
        val jobs = batchDao.getJobsForSession(sessionId)
        val failedItems = batchDao.getFailedItemsForSession(sessionId)
        if (failedItems.isEmpty()) return

        val now = System.currentTimeMillis()
        val affectedJobIds = failedItems.map { it.jobId }.toSet()
        var firstJobToRun: BatchJobEntity? = null

        for (job in jobs) {
            if (job.id in affectedJobIds) {
                batchDao.resetFailedItemsForJob(job.id)
                val targetStatus = if (firstJobToRun == null) BatchStatus.RUNNING else BatchStatus.IDLE
                batchDao.updateJobStatus(
                    jobId = job.id,
                    status = targetStatus,
                    message = "Reintentando archivos fallidos…",
                    updatedAt = now
                )
                if (firstJobToRun == null) {
                    firstJobToRun = job
                }
            }
        }

        if (session.direction == BatchDirection.UPLOAD) {
            mediaDao.updateSyncStateBatch(failedItems.map { it.mediaId }, SyncState.QUEUED, null)
        }

        batchSessionDao.updateStatus(sessionId, BatchSessionStatus.RUNNING, now)
        firstJobToRun?.let {
            enqueueJobOnSerializedQueue(it.id, session.wifiOnly, session.chargingOnly)
        }
    }

    internal fun enqueueJobOnSerializedQueue(
        jobId: String,
        wifiOnly: Boolean,
        chargingOnly: Boolean = false
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(chargingOnly)
            .build()
        val data = Data.Builder()
            .putString(BatchTransferWorker.KEY_JOB_ID, jobId)
            .build()
        val request = OneTimeWorkRequestBuilder<BatchTransferWorker>()
            .setConstraints(constraints)
            .setInputData(data)
            .build()
        workManager.enqueueUniqueWork(
            UNIQUE_TRANSFER_QUEUE,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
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

    companion object {
        const val UNIQUE_TRANSFER_QUEUE = "cista_transfer_queue"
        private const val AUTO_BACKUP_WORK_NAME = "cista_auto_backup_schedule"
    }
}
