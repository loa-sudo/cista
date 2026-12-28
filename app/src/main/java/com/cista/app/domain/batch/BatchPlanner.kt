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

    fun plan(
        allMedia: List<MediaItemEntity>,
        criteria: BatchSelectionCriteria
    ): PlannedBatch {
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
                    item.syncState != SyncState.UPLOADING
                BatchDirection.DOWNLOAD -> item.isInCloud && !item.hasLocalCopy
            }
        }

        val (supported, oversize) = eligible.partition {
            it.sizeBytes <= FileChunker.MAX_SUPPORTED_FILE_BYTES
        }

        val sorted = when (criteria.sortOrder) {
            BatchSortOrder.NEWEST_FIRST -> supported.sortedByDescending { it.dateTaken }
            BatchSortOrder.OLDEST_FIRST -> supported.sortedBy { it.dateTaken }
        }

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
}
