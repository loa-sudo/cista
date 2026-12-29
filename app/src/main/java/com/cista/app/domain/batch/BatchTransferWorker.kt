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
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.SyncState
import kotlinx.coroutines.delay

class BatchTransferWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        val container = (applicationContext as CistaApp).container
        val batchDao = container.database.batchDao()
        val mediaDao = container.database.mediaDao()
        val transferEngine = container.transferEngine
        val indexSyncManager = container.indexSyncManager

        val job = batchDao.getJob(jobId) ?: return Result.failure()
        if (job.status == BatchStatus.CANCELLED) {
            return Result.success()
        }

        val items = batchDao.getItemsForJob(jobId)
        val directionLabel = if (job.direction == BatchDirection.UPLOAD) "Subiendo lote" else "Descargando lote"

        setForegroundSafely(
            createForegroundInfo(
                directionLabel,
                "Retomando ${job.completedItems}/${job.totalItems}…",
                job.completedItems,
                job.totalItems
            )
        )

        batchDao.updateJobStatus(
            jobId = jobId,
            status = BatchStatus.RUNNING,
            message = if (job.completedItems > 0) {
                "Retomando donde quedó (${job.completedItems}/${job.totalItems})…"
            } else {
                "Iniciando transferencia…"
            },
            updatedAt = System.currentTimeMillis()
        )

        var completed = job.completedItems
        var failed = job.failedItems
        var transferredBytes = job.transferredBytes

        for (jobItem in items) {
            if (jobItem.state == "DONE" || jobItem.state == "SKIPPED") continue

            // Re-read job status to honor manual Pause or Cancel instantaneously
            val liveJob = batchDao.getJob(jobId) ?: return Result.success()
            if (liveJob.status == BatchStatus.PAUSED || liveJob.status == BatchStatus.CANCELLED) {
                return Result.success()
            }

            // For scheduled auto-backups: check schedule BETWEEN files so any active file finishes cleanly
            // before pausing the remaining queue until the next active time window.
            if (liveJob.isAutoScheduled) {
                val cfg = container.configStore.config.value
                if (!cfg.autoBackupWifiEnabled) {
                    batchDao.updateJobStatus(
                        jobId = jobId,
                        status = BatchStatus.PAUSED,
                        message = "Respaldo automático desactivado. Puedes reanudarlo cuando quieras.",
                        updatedAt = System.currentTimeMillis()
                    )
                    return Result.success()
                }
                if (!BackupScheduleWindow.isNowWithinConfigSchedule(cfg)) {
                    val startStr = BackupScheduleWindow.formatMinutes(cfg.autoBackupStartMinutes)
                    val endStr = BackupScheduleWindow.formatMinutes(cfg.autoBackupEndMinutes)
                    batchDao.updateJobStatus(
                        jobId = jobId,
                        status = BatchStatus.PAUSED,
                        message = "Horario finalizado ($startStr–$endStr). Retomará automáticamente en la próxima franja.",
                        updatedAt = System.currentTimeMillis()
                    )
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
                    directionLabel,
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
                                statusMessage = "Subiendo ${media.fileName}…",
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
                                currentProgress = 0.25f,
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
                                statusMessage = "Descargando ${media.fileName}…",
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
                                currentProgress = 0.25f,
                                statusMessage = msg,
                                updatedAt = System.currentTimeMillis()
                            )
                        }
                    )
                }

                completed++
                transferredBytes += media.sizeBytes
                batchDao.updateItemState(jobId, jobItem.mediaId, "DONE", null)
                batchDao.updateJobProgress(
                    jobId = jobId,
                    completed = completed,
                    failed = failed,
                    transferredBytes = transferredBytes,
                    currentFileName = media.fileName,
                    currentProgress = 1f,
                    statusMessage = "$completed de ${job.totalItems} completados",
                    updatedAt = System.currentTimeMillis()
                )

                // Gentle rate-limit spacing between uploads to stay well within Telegram's 20 msg/min window
                if (job.direction == BatchDirection.UPLOAD && completed < job.totalItems) {
                    delay(3_100L)
                }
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

        // Automatically sync the pinned cloud index in Telegram after uploads finish
        if (job.direction == BatchDirection.UPLOAD && completed > 0) {
            batchDao.updateJobStatus(
                jobId = jobId,
                status = BatchStatus.RUNNING,
                message = "Actualizando índice de respaldo fijado en Telegram…",
                updatedAt = System.currentTimeMillis()
            )
            runCatching { indexSyncManager.pushIndexToTelegram() }
        }

        val finalStatus = if (failed > 0 && completed == 0) BatchStatus.FAILED else BatchStatus.COMPLETED
        val summaryText = when {
            failed == 0 -> "Lote completado: $completed elementos procesados sin errores."
            completed > 0 -> "Completado parcialmente: $completed exitosos, $failed con error."
            else -> "No se pudo completar el lote ($failed errores). Revisa tu conexión."
        }
        batchDao.updateJobStatus(
            jobId = jobId,
            status = finalStatus,
            message = summaryText,
            updatedAt = System.currentTimeMillis()
        )
        return Result.success()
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
