package com.cista.app

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchPlannerTest {

    private fun fakeMedia(
        id: String,
        sizeMb: Long,
        dateTaken: Long,
        bucket: String = "Cámara",
        type: MediaType = MediaType.PHOTO,
        state: SyncState = SyncState.LOCAL_ONLY,
        hasLocal: Boolean = true,
        trashed: Boolean = false
    ) = MediaItemEntity(
        id = id,
        localUri = if (hasLocal) "content://media/$id" else null,
        fileName = "$id.${if (type == MediaType.VIDEO) "mp4" else "jpg"}",
        mimeType = if (type == MediaType.VIDEO) "video/mp4" else "image/jpeg",
        mediaType = type,
        sizeBytes = sizeMb * 1024L * 1024L,
        dateTaken = dateTaken,
        dateAdded = dateTaken,
        bucketName = bucket,
        syncState = state,
        telegramMessageId = if (state == SyncState.BACKED_UP || state == SyncState.CLOUD_ONLY) 99L else null,
        telegramFileId = if (state == SyncState.BACKED_UP || state == SyncState.CLOUD_ONLY) "file_$id" else null,
        isTrashed = trashed
    )

    @Test
    fun `plans upload batch respecting count cap, size cap, sort order, and excluding backed up or trashed items`() {
        val library = listOf(
            fakeMedia("m1", sizeMb = 5, dateTaken = 1000L),
            fakeMedia("m2", sizeMb = 8, dateTaken = 3000L),
            fakeMedia("m3", sizeMb = 25, dateTaken = 2000L, type = MediaType.VIDEO),
            fakeMedia("m4", sizeMb = 10, dateTaken = 4000L, state = SyncState.BACKED_UP),
            fakeMedia("m5", sizeMb = 4, dateTaken = 5000L, trashed = true)
        )

        val planned = BatchPlanner.plan(
            allMedia = library,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                maxFilesInBatch = 2,
                maxTotalBatchBytes = 40L * 1024L * 1024L,
                sortOrder = BatchSortOrder.NEWEST_FIRST
            )
        )

        assertEquals(3, planned.totalEligibleBeforeCaps)
        assertEquals(listOf("m2", "m3"), planned.selectedItems.map { it.id })
        assertEquals(1, planned.chunkedItemsCount) // m3 is 25 MB > 20 MB
    }

    @Test
    fun `plans download batch only for cloud-only items and flags videos over 500 MB`() {
        val library = listOf(
            fakeMedia("c1", sizeMb = 600, dateTaken = 1000L, type = MediaType.VIDEO, state = SyncState.CLOUD_ONLY, hasLocal = false),
            fakeMedia("c2", sizeMb = 4, dateTaken = 2000L, state = SyncState.CLOUD_ONLY, hasLocal = false),
            fakeMedia("l1", sizeMb = 3, dateTaken = 3000L, state = SyncState.BACKED_UP, hasLocal = true)
        )

        val planned = BatchPlanner.plan(
            allMedia = library,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.DOWNLOAD,
                maxFilesInBatch = 10,
                maxTotalBatchBytes = 1000L * 1024L * 1024L,
                sortOrder = BatchSortOrder.OLDEST_FIRST,
                largeFileWarningBytes = 500L * 1024L * 1024L
            )
        )

        assertEquals(listOf("c1", "c2"), planned.selectedItems.map { it.id })
        assertEquals(1, planned.largeFilesAboveWarning.size)
        assertEquals("c1", planned.largeFilesAboveWarning.first().id)
    }
}
