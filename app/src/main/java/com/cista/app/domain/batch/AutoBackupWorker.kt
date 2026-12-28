package com.cista.app.domain.batch

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cista.app.core.CistaApp
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSortOrder

/**
 * Optional background auto-backup worker (disabled by default; enabled from Settings).
 * Periodically scans for new photos/videos on Wi-Fi and enqueues a gentle 15-file batch.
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

        container.scanner.syncDeviceGallery()
        val allActive = container.database.mediaDao().getAllActive()
        val planned = BatchPlanner.plan(
            allMedia = allActive,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                maxFilesInBatch = 15,
                maxTotalBatchBytes = 150L * 1024L * 1024L,
                sortOrder = BatchSortOrder.NEWEST_FIRST,
                wifiOnly = true
            )
        )
        if (planned.selectedItems.isNotEmpty()) {
            container.batchManager.startPlannedBatch(
                title = "Respaldo automático (Wi-Fi)",
                criteria = BatchSelectionCriteria(
                    direction = BatchDirection.UPLOAD,
                    maxFilesInBatch = 15,
                    maxTotalBatchBytes = 150L * 1024L * 1024L,
                    sortOrder = BatchSortOrder.NEWEST_FIRST,
                    wifiOnly = true
                ),
                planned = planned
            )
        }
        return Result.success()
    }
}
