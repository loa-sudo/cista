package com.cista.app.domain.batch

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.cista.app.core.CistaApp
import com.cista.app.core.HumanErrorMapper
import com.cista.app.core.TelegramApiException
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.SyncState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

class BatchTransferWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        val container = (applicationContext as CistaApp).container
        container.configStore.awaitSecretsLoaded()

        val batchDao = container.database.batchDao()
        val sessionDao = container.database.batchSessionDao()
        val mediaDao = container.database.mediaDao()
        val transferEngine = container.transferEngine
        val indexSyncManager = container.indexSyncManager

        val job = batchDao.getJob(jobId) ?: return Result.failure()
        if (job.status == BatchStatus.CANCELLED || job.status == BatchStatus.PAUSED) {
            return Result.success()
        }

        val sessionId = job.sessionId
        val items = batchDao.getItemsForJob(jobId)
        val directionLabel = if (job.direction == BatchDirection.UPLOAD) "Subiendo" else "Descargando"
        val batchPrefix = if (job.totalBatchesInSession > 1) {
            "Lote ${job.batchIndex}/${job.totalBatchesInSession} · "
        } else ""

        setForegroundSafely(
            createForegroundInfo(
                "$directionLabel ${batchPrefix}lote",
                "Retomando ${job.completedItems}/${job.totalItems}…",
                job.completedItems,
                job.totalItems
            )
        )

        val startNow = System.currentTimeMillis()
        batchDao.updateJobStatus(
            jobId = jobId,
            status = BatchStatus.RUNNING,
            message = if (job.completedItems > 0) {
                "${batchPrefix}Retomando (${job.completedItems}/${job.totalItems})…"
            } else {
                "${batchPrefix}Iniciando transferencia…"
            },
            updatedAt = startNow
        )
        if (sessionId != null) {
            sessionDao.updateStatus(sessionId, BatchSessionStatus.RUNNING, startNow)
        }

        var completed = items.count { it.state == "DONE" }
        var failed = items.count { it.state == "FAILED" }
        var transferredBytes = job.transferredBytes

        for (jobItem in items) {
            if (jobItem.state == "DONE" || jobItem.state == "SKIPPED") continue

            val liveJob = batchDao.getJob(jobId) ?: return Result.success()
            if (liveJob.status == BatchStatus.PAUSED || liveJob.status == BatchStatus.CANCELLED) {
                return Result.success()
            }

            if (liveJob.isAutoScheduled) {
                val cfg = container.configStore.config.value
                if (!cfg.autoBackupWifiEnabled) {
                    batchDao.updateJobStatus(
                        jobId = jobId,
                        status = BatchStatus.PAUSED,
                        message = "Respaldo automático desactivado. Puedes reanudarlo cuando quieras.",
                        updatedAt = System.currentTimeMillis()
                    )
                    if (sessionId != null) {
                        sessionDao.updateStatus(sessionId, BatchSessionStatus.PAUSED, System.currentTimeMillis())
                    }
                    return Result.success()
                }
                if (!BackupScheduleWindow.isNowWithinConfigSchedule(cfg)) {
                    val startStr = BackupScheduleWindow.formatMinutes(cfg.autoBackupStartMinutes)
                    val endStr = BackupScheduleWindow.formatMinutes(cfg.autoBackupEndMinutes)
                    batchDao.updateJobStatus(
                        jobId = jobId,
                        status = BatchStatus.PAUSED,
                        message = "Horario finalizado ($startStr–$endStr). Retomará en la próxima franja.",
                        updatedAt = System.currentTimeMillis()
                    )
                    if (sessionId != null) {
                        sessionDao.updateStatus(sessionId, BatchSessionStatus.PAUSED, System.currentTimeMillis())
                    }
                    return Result.success()
                }
            }

            if (liveJob.wifiOnly && !isOnWifi(applicationContext)) {
                batchDao.updateJobStatus(
                    jobId = jobId,
                    status = BatchStatus.PAUSED,
                    message = "Pausado: esperando conexión Wi-Fi para retomar exactamente donde quedó.",
                    updatedAt = System.currentTimeMillis()
                )
                if (sessionId != null) {
                    sessionDao.updateStatus(sessionId, BatchSessionStatus.PAUSED, System.currentTimeMillis())
                }
                return Result.retry()
            }

            val media = mediaDao.getById(jobItem.mediaId)
            if (media == null) {
                batchDao.updateItemState(jobId, jobItem.mediaId, "SKIPPED", "Archivo no encontrado")
                continue
            }

            batchDao.updateItemState(jobId, jobItem.mediaId, "RUNNING", null)
            setForegroundSafely(
                createForegroundInfo(
                    "$directionLabel ${batchPrefix}lote",
                    "${completed + 1}/${job.totalItems} · ${media.fileName}",
                    completed,
                    job.totalItems
                )
            )

            try {
                if (job.direction == BatchDirection.UPLOAD) {
                    transferEngine.uploadMediaItem(
                        item = media,
                        onProgress = { progress ->
                            batchDao.updateJobProgress(
                                jobId = jobId,
                                completed = completed,
                                failed = failed,
                                transferredBytes = transferredBytes,
                                currentFileName = media.fileName,
                                currentProgress = progress,
                                statusMessage = "${batchPrefix}Subiendo ${media.fileName}…",
                                updatedAt = System.currentTimeMillis()
                            )
                        },
                        onStatusMessage = { msg ->
                            batchDao.updateJobProgress(
                                jobId = jobId,
                                completed = completed,
                                failed = failed,
                                transferredBytes = transferredBytes,
                                currentFileName = media.fileName,
                                currentProgress = 0.1f,
                                statusMessage = msg,
                                updatedAt = System.currentTimeMillis()
                            )
                        }
                    )
                } else {
                    transferEngine.downloadMediaItem(
                        item = media,
                        saveToDeviceGallery = true,
                        onProgress = { progress ->
                            batchDao.updateJobProgress(
                                jobId = jobId,
                                completed = completed,
                                failed = failed,
                                transferredBytes = transferredBytes,
                                currentFileName = media.fileName,
                                currentProgress = progress,
                                statusMessage = "${batchPrefix}Descargando ${media.fileName}…",
                                updatedAt = System.currentTimeMillis()
                            )
                        },
                        onStatusMessage = { msg ->
                            batchDao.updateJobProgress(
                                jobId = jobId,
                                completed = completed,
                                failed = failed,
                                transferredBytes = transferredBytes,
                                currentFileName = media.fileName,
                                currentProgress = 0.1f,
                                statusMessage = msg,
                                updatedAt = System.currentTimeMillis()
                            )
                        }
                    )
                }

                completed++
                transferredBytes += media.sizeBytes
                batchDao.updateItemState(jobId, jobItem.mediaId, "DONE", null)
                val nowDone = System.currentTimeMillis()
                batchDao.updateJobProgress(
                    jobId = jobId,
                    completed = completed,
                    failed = failed,
                    transferredBytes = transferredBytes,
                    currentFileName = media.fileName,
                    currentProgress = 1f,
                    statusMessage = "$batchPrefix$completed de ${job.totalItems} completados",
                    updatedAt = nowDone
                )
                if (sessionId != null) {
                    syncSessionTotals(sessionId, sessionDao, batchDao, nowDone)
                }

                if (job.direction == BatchDirection.UPLOAD && completed < job.totalItems) {
                    delay(3_100L)
                }
            } catch (ce: CancellationException) {
                // Never mark cancelled items as FAILED when WorkManager pauses/cancels the queue
                val latest = batchDao.getJob(jobId)
                if (latest?.status == BatchStatus.CANCELLED) {
                    mediaDao.updateSyncState(media.id, SyncState.LOCAL_ONLY, null)
                } else {
                    mediaDao.updateSyncState(media.id, SyncState.QUEUED, null)
                }
                batchDao.updateItemState(jobId, jobItem.mediaId, "PENDING", null)
                throw ce
            } catch (ex: TelegramApiException) {
                if (ex.errorCode == 429 && (ex.retryAfterSeconds ?: 0) > 60) {
                    mediaDao.updateSyncState(media.id, SyncState.QUEUED, null)
                    batchDao.updateItemState(jobId, jobItem.mediaId, "PENDING", null)
                    batchDao.updateJobStatus(
                        jobId = jobId,
                        status = BatchStatus.RUNNING,
                        message = "Límite de Telegram: reintentando automáticamente en unos minutos…",
                        updatedAt = System.currentTimeMillis()
                    )
                    return Result.retry()
                }
                failed++
                val human = HumanErrorMapper.map(ex)
                mediaDao.updateSyncState(media.id, SyncState.FAILED, "${human.title}: ${human.message}")
                batchDao.updateItemState(jobId, jobItem.mediaId, "FAILED", "${human.title}: ${human.message}")
                batchDao.updateJobProgress(
                    jobId = jobId,
                    completed = completed,
                    failed = failed,
                    transferredBytes = transferredBytes,
                    currentFileName = media.fileName,
                    currentProgress = 0f,
                    statusMessage = "${human.title} — ${human.suggestion}",
                    updatedAt = System.currentTimeMillis()
                )
            } catch (t: Throwable) {
                failed++
                val human = HumanErrorMapper.map(t)
                mediaDao.updateSyncState(media.id, SyncState.FAILED, "${human.title}: ${human.message}")
                batchDao.updateItemState(jobId, jobItem.mediaId, "FAILED", "${human.title}: ${human.message}")
                batchDao.updateJobProgress(
                    jobId = jobId,
                    completed = completed,
                    failed = failed,
                    transferredBytes = transferredBytes,
                    currentFileName = media.fileName,
                    currentProgress = 0f,
                    statusMessage = "${human.title} — ${human.suggestion}",
                    updatedAt = System.currentTimeMillis()
                )
            }
        }

        // Checkpoint the pinned cloud index in Telegram after every upload sub-batch completes
        if (job.direction == BatchDirection.UPLOAD && completed > 0) {
            batchDao.updateJobStatus(
                jobId = jobId,
                status = BatchStatus.RUNNING,
                message = "${batchPrefix}Guardando punto de control del índice en Telegram…",
                updatedAt = System.currentTimeMillis()
            )
            runCatching { indexSyncManager.pushIndexToTelegram() }
        }

        val finalStatus = if (failed > 0 && completed == 0) BatchStatus.FAILED else BatchStatus.COMPLETED
        val summaryText = when {
            failed == 0 -> "${batchPrefix}Completado: $completed elementos sin errores."
            completed > 0 -> "${batchPrefix}Parcial: $completed exitosos, $failed con error."
            else -> "${batchPrefix}No se pudo completar ($failed errores)."
        }
        val finishTime = System.currentTimeMillis()
        batchDao.updateJobStatus(jobId, finalStatus, summaryText, finishTime)

        // Session handoff: automatically chain the next pending sub-batch or finalize the session
        if (sessionId != null) {
            val allJobs = batchDao.getJobsForSession(sessionId)
            val totalCompletedItems = allJobs.sumOf { it.completedItems }
            val totalFailedItems = allJobs.sumOf { it.failedItems }
            val totalTransferred = allJobs.sumOf { it.transferredBytes }
            val completedBatches = allJobs.count { it.status == BatchStatus.COMPLETED || it.status == BatchStatus.FAILED }
            val nextJob = allJobs.firstOrNull { it.status == BatchStatus.IDLE }

            if (nextJob != null && sessionDao.getSession(sessionId)?.status == BatchSessionStatus.RUNNING) {
                sessionDao.updateProgress(
                    sessionId = sessionId,
                    completedBatches = completedBatches,
                    completedItems = totalCompletedItems,
                    failedItems = totalFailedItems,
                    transferredBytes = totalTransferred,
                    updatedAt = finishTime
                )
                container.batchManager.enqueueJobOnSerializedQueue(nextJob.id, nextJob.wifiOnly, nextJob.chargingOnly)
            } else {
                val finalSessionStatus = when {
                    totalFailedItems > 0 -> BatchSessionStatus.PARTIAL_FAILED
                    else -> BatchSessionStatus.COMPLETED
                }
                sessionDao.updateStatusAndProgress(
                    sessionId = sessionId,
                    status = finalSessionStatus,
                    completedBatches = completedBatches,
                    completedItems = totalCompletedItems,
                    failedItems = totalFailedItems,
                    transferredBytes = totalTransferred,
                    updatedAt = finishTime
                )
            }
        }

        return Result.success()
    }

    private suspend fun syncSessionTotals(
        sessionId: String,
        sessionDao: com.cista.app.data.local.BatchSessionDao,
        batchDao: com.cista.app.data.local.BatchDao,
        updatedAt: Long
    ) {
        val jobs = batchDao.getJobsForSession(sessionId)
        val completedBatches = jobs.count { it.status == BatchStatus.COMPLETED || it.status == BatchStatus.FAILED }
        sessionDao.updateProgress(
            sessionId = sessionId,
            completedBatches = completedBatches,
            completedItems = jobs.sumOf { it.completedItems },
            failedItems = jobs.sumOf { it.failedItems },
            transferredBytes = jobs.sumOf { it.transferredBytes },
            updatedAt = updatedAt
        )
    }

    private suspend fun setForegroundSafely(info: ForegroundInfo) {
        runCatching { setForeground(info) }
    }

    private fun createForegroundInfo(
        title: String,
        subtitle: String,
        progress: Int,
        max: Int
    ): ForegroundInfo {
        val notification: Notification = NotificationCompat.Builder(
            applicationContext,
            CistaApp.CHANNEL_TRANSFERS
        )
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Cista. · $title")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max.coerceAtLeast(1), progress.coerceAtLeast(0), max <= 0)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    companion object {
        const val KEY_JOB_ID = "batch_job_id"
        private const val NOTIFICATION_ID = 4102
    }
}
