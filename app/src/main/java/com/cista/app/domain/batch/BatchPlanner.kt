package com.cista.app.domain.batch

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.telegram.FileChunker

data class BatchSelectionCriteria(
    val direction: BatchDirection = BatchDirection.UPLOAD,
    val explicitIds: Set<String> = emptySet(),
    val bucketNames: Set<String> = emptySet(),
    val mediaTypes: Set<MediaType> = setOf(MediaType.PHOTO, MediaType.VIDEO),
    val fromDateMillis: Long? = null,
    val toDateMillis: Long? = null,
    val maxSingleFileBytes: Long? = null,
    val maxFilesInBatch: Int = 25,
    val maxTotalBatchBytes: Long = 250L * 1024L * 1024L, // 250 MB default gentle batch
    val sortOrder: BatchSortOrder = BatchSortOrder.NEWEST_FIRST,
    val wifiOnly: Boolean = true,
    val largeFileWarningBytes: Long = 500L * 1024L * 1024L
)

data class PlannedBatch(
    val selectedItems: List<MediaItemEntity>,
    val totalEligibleBeforeCaps: Int,
    val totalBytes: Long,
    val chunkedItemsCount: Int,
    val largeFilesAboveWarning: List<MediaItemEntity>,
    val skippedUnsupportedOversizeCount: Int
)

object BatchPlanner {

    const val DEFAULT_SUB_BATCH_MAX_FILES = 100
    const val DEFAULT_SUB_BATCH_MAX_BYTES = 1024L * 1024L * 1024L // 1 GiB

    fun plan(
        allMedia: List<MediaItemEntity>,
        criteria: BatchSelectionCriteria
    ): PlannedBatch {
        val (supported, oversize) = filterEligible(allMedia, criteria)
        val sorted = sortEligible(supported, criteria.sortOrder)

        val picked = mutableListOf<MediaItemEntity>()
        var accumulatedBytes = 0L

        for (item in sorted) {
            if (picked.size >= criteria.maxFilesInBatch) break
            // Always allow at least 1 item even if a single large video exceeds maxTotalBatchBytes
            if (picked.isNotEmpty() &&
                criteria.maxTotalBatchBytes > 0L &&
                accumulatedBytes + item.sizeBytes > criteria.maxTotalBatchBytes
            ) {
                continue
            }
            picked.add(item)
            accumulatedBytes += item.sizeBytes
        }

        return PlannedBatch(
            selectedItems = picked,
            totalEligibleBeforeCaps = supported.size,
            totalBytes = accumulatedBytes,
            chunkedItemsCount = picked.count { FileChunker.needsChunking(it.sizeBytes) },
            largeFilesAboveWarning = picked.filter { it.sizeBytes >= criteria.largeFileWarningBytes },
            skippedUnsupportedOversizeCount = oversize.size
        )
    }

    /**
     * Deterministically partitions ALL eligible items (device folder, virtual album via explicitIds,
     * or custom filters) into sequential sub-batches honoring [subBatchMaxFiles] and [subBatchMaxBytes]
     * with zero duplicates and zero silent drops. Single supported files (> subBatchMaxBytes, <= 2 GiB)
     * are isolated into their own 1-item sub-batch.
     */
    fun planAllBatches(
        allMedia: List<MediaItemEntity>,
        criteria: BatchSelectionCriteria,
        subBatchMaxFiles: Int = DEFAULT_SUB_BATCH_MAX_FILES,
        subBatchMaxBytes: Long = DEFAULT_SUB_BATCH_MAX_BYTES
    ): List<PlannedBatch> {
        val safeMaxFiles = subBatchMaxFiles.coerceAtLeast(1)
        val safeMaxBytes = subBatchMaxBytes.coerceAtLeast(0L)
        val (supported, oversize) = filterEligible(allMedia, criteria)
        if (supported.isEmpty()) return emptyList()

        val sorted = sortEligible(supported, criteria.sortOrder)
        val batches = mutableListOf<PlannedBatch>()
        val current = mutableListOf<MediaItemEntity>()
        var currentBytes = 0L

        fun flushCurrent() {
            if (current.isEmpty()) return
            val snapshot = current.toList()
            batches.add(
                PlannedBatch(
                    selectedItems = snapshot,
                    totalEligibleBeforeCaps = supported.size,
                    totalBytes = currentBytes,
                    chunkedItemsCount = snapshot.count { FileChunker.needsChunking(it.sizeBytes) },
                    largeFilesAboveWarning = snapshot.filter { it.sizeBytes >= criteria.largeFileWarningBytes },
                    skippedUnsupportedOversizeCount = oversize.size
                )
            )
            current.clear()
            currentBytes = 0L
        }

        for (item in sorted) {
            val itemExceedsSingleCap = safeMaxBytes > 0L && item.sizeBytes > safeMaxBytes
            if (itemExceedsSingleCap) {
                // Keep preceding items together, isolate the giant supported file in its own sub-batch
                flushCurrent()
                current.add(item)
                currentBytes = item.sizeBytes
                flushCurrent()
                continue
            }
            val wouldExceedFiles = current.size >= safeMaxFiles
            val wouldExceedBytes = safeMaxBytes > 0L &&
                current.isNotEmpty() &&
                currentBytes + item.sizeBytes > safeMaxBytes
            if (wouldExceedFiles || wouldExceedBytes) {
                flushCurrent()
            }
            current.add(item)
            currentBytes += item.sizeBytes
        }
        flushCurrent()

        return batches
    }

    private fun filterEligible(
        allMedia: List<MediaItemEntity>,
        criteria: BatchSelectionCriteria
    ): Pair<List<MediaItemEntity>, List<MediaItemEntity>> {
        val eligible = allMedia.filter { item ->
            if (item.isTrashed) return@filter false
            if (item.mediaType !in criteria.mediaTypes) return@filter false
            if (criteria.explicitIds.isNotEmpty() && item.id !in criteria.explicitIds) return@filter false
            if (criteria.bucketNames.isNotEmpty() && item.bucketName !in criteria.bucketNames) return@filter false
            if (criteria.fromDateMillis != null && item.dateTaken < criteria.fromDateMillis) return@filter false
            if (criteria.toDateMillis != null && item.dateTaken > criteria.toDateMillis) return@filter false
            if (criteria.maxSingleFileBytes != null && item.sizeBytes > criteria.maxSingleFileBytes) return@filter false

            when (criteria.direction) {
                BatchDirection.UPLOAD -> item.hasLocalCopy &&
                    item.syncState != SyncState.BACKED_UP &&
                    item.syncState != SyncState.UPLOADING &&
                    item.syncState != SyncState.QUEUED &&
                    item.syncState != SyncState.CLOUD_ONLY &&
                    item.syncState != SyncState.DOWNLOADING
                BatchDirection.DOWNLOAD -> item.isInCloud && !item.hasLocalCopy
            }
        }
        return eligible.partition { it.sizeBytes <= FileChunker.MAX_SUPPORTED_FILE_BYTES }
    }

    private fun sortEligible(
        items: List<MediaItemEntity>,
        sortOrder: BatchSortOrder
    ): List<MediaItemEntity> = when (sortOrder) {
        BatchSortOrder.NEWEST_FIRST -> items.sortedWith(
            compareByDescending<MediaItemEntity> { it.dateTaken }.thenBy { it.id }
        )
        BatchSortOrder.OLDEST_FIRST -> items.sortedWith(
            compareBy<MediaItemEntity> { it.dateTaken }.thenBy { it.id }
        )
    }
}
