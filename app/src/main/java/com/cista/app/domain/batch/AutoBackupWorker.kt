package com.cista.app.domain.batch

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cista.app.core.CistaApp
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSortOrder

/**
 * Scheduled automatic background backup worker.
 * - Respects user-configured time window (including overnight windows like 23:00–06:00).
 * - Resumes any interrupted/paused automatic batch from its exact remaining file/chunk first.
 * - Restricts uploads to selected folders (e.g. WhatsApp Images, Camera) when configured.
 */
class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as CistaApp).container
        val cfg = container.configStore.config.value
        if (!cfg.isConfigured || !cfg.autoBackupWifiEnabled) {
            return Result.success()
        }

        if (!BackupScheduleWindow.isNowWithinConfigSchedule(cfg)) {
            return Result.success()
        }

        val batchDao = container.database.batchDao()

        // If a batch is already running, let it continue without spawning a duplicate
        if (batchDao.getLatestRunningJob() != null) {
            return Result.success()
        }

        // First: resume any paused auto-backup batch exactly where it left off
        val pausedAuto = batchDao.getLatestPausedAutoJob()
        if (pausedAuto != null) {
            container.batchManager.resumeBatch(pausedAuto.id)
            return Result.success()
        }

        // Otherwise scan device gallery and enqueue a fresh scheduled batch for selected folders
        container.scanner.syncDeviceGallery()
        val allActive = container.database.mediaDao().getAllActive()
        val criteria = BatchSelectionCriteria(
            direction = BatchDirection.UPLOAD,
            bucketNames = cfg.autoBackupFolders,
            maxFilesInBatch = 25,
            maxTotalBatchBytes = 350L * 1024L * 1024L,
            sortOrder = BatchSortOrder.NEWEST_FIRST,
            wifiOnly = cfg.autoBackupWifiOnly
        )
        val planned = BatchPlanner.plan(allMedia = allActive, criteria = criteria)
        if (planned.selectedItems.isNotEmpty()) {
            val folderTag = if (cfg.autoBackupFolders.isEmpty()) {
                "todas las carpetas"
            } else {
                cfg.autoBackupFolders.take(2).joinToString(", ")
            }
            container.batchManager.startPlannedBatch(
                title = "Respaldo automático ($folderTag)",
                criteria = criteria,
                planned = planned,
                isAutoScheduled = true
            )
        }
        return Result.success()
    }
}
