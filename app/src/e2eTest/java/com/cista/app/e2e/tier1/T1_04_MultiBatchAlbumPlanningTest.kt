package com.cista.app.e2e.tier1

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.SyncState
import com.cista.app.domain.batch.BatchManager
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.e2e.support.E2eFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 1 — F-E2E-4: Full-Album Multi-Batch Planning Feature Coverage.
 */
class T1_04_MultiBatchAlbumPlanningTest {

    @Test
    fun planAllBatchesPartitions250PhotoDeviceFolderIntoThree100FileSubBatches() {
        val folderItems = (0 until 250).map { i ->
            E2eFixtures.mediaItem(
                id = "cam-$i",
                bucketName = "Viaje 2025",
                sizeBytes = 2L * 1024L * 1024L,
                dateTaken = E2eFixtures.epochMillis(2025, 8, 1) + i * 60_000L,
                syncState = SyncState.LOCAL_ONLY
            )
        }
        val otherFolder = (0 until 20).map { i ->
            E2eFixtures.mediaItem(
                id = "other-$i",
                bucketName = "Capturas",
                sizeBytes = 1L * 1024L * 1024L,
                syncState = SyncState.LOCAL_ONLY
            )
        }

        val batches = BatchPlanner.planAllBatches(
            allMedia = folderItems + otherFolder,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                bucketNames = setOf("Viaje 2025")
            ),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )

        assertEquals(3, batches.size)
        assertEquals(listOf(100, 100, 50), batches.map { it.selectedItems.size })

        val plannedIds = batches.flatMap { b -> b.selectedItems.map { it.id } }
        assertEquals("Zero duplicates allowed across sub-batches", 250, plannedIds.toSet().size)
        assertEquals(folderItems.map { it.id }.toSet(), plannedIds.toSet())
    }

    @Test
    fun planAllBatchesEnforcesOneGibibyteSubBatchByteCapWithoutDropsOrDuplicates() {
        val oneHundredMb = 100L * 1024L * 1024L
        val oneGiB = 1024L * 1024L * 1024L
        val items = (0 until 25).map { i ->
            E2eFixtures.mediaItem(
                id = "vid-$i",
                fileName = "VID_$i.mp4",
                sizeBytes = oneHundredMb,
                dateTaken = E2eFixtures.epochMillis(2025, 8, 10) + i * 10_000L,
                syncState = SyncState.LOCAL_ONLY
            )
        }

        val batches = BatchPlanner.planAllBatches(
            allMedia = items,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = oneGiB
        )

        assertTrue("25 x 100 MiB requires at least 3 x 1 GiB sub-batches", batches.size >= 3)
        val flattened = batches.flatMap { it.selectedItems }
        assertEquals(items.size, flattened.size)
        assertEquals(items.map { it.id }.toSet(), flattened.map { it.id }.toSet())
        for (batch in batches) {
            assertTrue(batch.selectedItems.size <= 100)
            assertTrue(
                "Each sub-batch must respect 1 GiB byte cap (actual=${batch.totalBytes})",
                batch.selectedItems.size == 1 || batch.totalBytes <= oneGiB
            )
            assertEquals(batch.selectedItems.sumOf { it.sizeBytes }, batch.totalBytes)
        }
    }

    @Test
    fun planAllBatchesSupportsVirtualAlbumsViaExplicitIdsAcrossMultipleFolders() {
        val allMedia = (0 until 160).map { i ->
            val bucket = when (i % 3) {
                0 -> "Cámara"
                1 -> "WhatsApp Images"
                else -> "Descargas"
            }
            E2eFixtures.mediaItem(
                id = "media-$i",
                bucketName = bucket,
                sizeBytes = 2L * 1024L * 1024L,
                dateTaken = E2eFixtures.epochMillis(2025, 6, 1) + i * 1_000L,
                syncState = SyncState.LOCAL_ONLY
            )
        }
        val virtualAlbumIds = (0 until 125).map { "media-$it" }.toSet()

        val batches = BatchPlanner.planAllBatches(
            allMedia = allMedia,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                explicitIds = virtualAlbumIds
            ),
            subBatchMaxFiles = 50,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )

        assertEquals(3, batches.size)
        assertEquals(listOf(50, 50, 25), batches.map { it.selectedItems.size })
        val plannedIds = batches.flatMap { b -> b.selectedItems.map { it.id } }.toSet()
        assertEquals(virtualAlbumIds, plannedIds)
    }

    @Test
    fun planAndPlanAllBatchesExcludeQueuedUploadingAndBackedUpItemsOnUpload() {
        val items = listOf(
            E2eFixtures.mediaItem("local-1", syncState = SyncState.LOCAL_ONLY),
            E2eFixtures.mediaItem("failed-1", syncState = SyncState.FAILED),
            E2eFixtures.mediaItem("queued-1", syncState = SyncState.QUEUED),
            E2eFixtures.mediaItem("uploading-1", syncState = SyncState.UPLOADING),
            E2eFixtures.mediaItem("backed-1", syncState = SyncState.BACKED_UP),
            E2eFixtures.mediaItem(
                "cloud-1",
                localUri = null,
                syncState = SyncState.CLOUD_ONLY,
                telegramMessageId = 10L,
                telegramFileId = "f10"
            )
        )

        val single = BatchPlanner.plan(
            allMedia = items,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD, maxFilesInBatch = 100)
        )
        assertEquals(setOf("local-1", "failed-1"), single.selectedItems.map { it.id }.toSet())

        val multi = BatchPlanner.planAllBatches(
            allMedia = items,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD),
            subBatchMaxFiles = 100
        )
        assertEquals(1, multi.size)
        assertEquals(setOf("local-1", "failed-1"), multi[0].selectedItems.map { it.id }.toSet())
    }

    @Test
    fun singleBatchPlanPreservesMaxFilesAndByteCapCriteria() {
        val items = (0 until 40).map { i ->
            E2eFixtures.mediaItem(
                id = "single-$i",
                sizeBytes = 10L * 1024L * 1024L,
                dateTaken = E2eFixtures.epochMillis(2025, 5, 1) + i * 5_000L,
                syncState = SyncState.LOCAL_ONLY
            )
        }

        val cappedByFiles = BatchPlanner.plan(
            allMedia = items,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                maxFilesInBatch = 12,
                maxTotalBatchBytes = 500L * 1024L * 1024L
            )
        )
        assertEquals(12, cappedByFiles.selectedItems.size)
        assertEquals(40, cappedByFiles.totalEligibleBeforeCaps)

        val cappedByBytes = BatchPlanner.plan(
            allMedia = items,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                maxFilesInBatch = 100,
                maxTotalBatchBytes = 55L * 1024L * 1024L
            )
        )
        assertEquals(5, cappedByBytes.selectedItems.size)
        assertEquals(50L * 1024L * 1024L, cappedByBytes.totalBytes)
    }

    @Test
    fun batchPlannerOrdersItemsDeterministicallyAndExposesUniqueTransferQueueName() {
        assertEquals("cista_transfer_queue", BatchManager.UNIQUE_TRANSFER_QUEUE)

        val items = listOf(
            E2eFixtures.mediaItem("t2", dateTaken = 2_000L, sizeBytes = 1_000L),
            E2eFixtures.mediaItem("t1", dateTaken = 1_000L, sizeBytes = 1_000L),
            E2eFixtures.mediaItem("t3", dateTaken = 3_000L, sizeBytes = 1_000L)
        )

        val newestFirst = BatchPlanner.planAllBatches(
            allMedia = items,
            criteria = BatchSelectionCriteria(sortOrder = BatchSortOrder.NEWEST_FIRST),
            subBatchMaxFiles = 2
        )
        assertEquals(listOf("t3", "t2", "t1"), newestFirst.flatMap { b -> b.selectedItems.map { it.id } })

        val oldestFirst = BatchPlanner.planAllBatches(
            allMedia = items,
            criteria = BatchSelectionCriteria(sortOrder = BatchSortOrder.OLDEST_FIRST),
            subBatchMaxFiles = 2
        )
        assertEquals(listOf("t1", "t2", "t3"), oldestFirst.flatMap { b -> b.selectedItems.map { it.id } })
    }
}
