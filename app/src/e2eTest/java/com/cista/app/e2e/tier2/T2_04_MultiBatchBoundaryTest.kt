package com.cista.app.e2e.tier2

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.SyncState
import com.cista.app.data.telegram.FileChunker
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.e2e.support.E2eFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 2 — F-E2E-4: Full-Album Multi-Batch Planner Boundary & Negative Cases.
 */
class T2_04_MultiBatchBoundaryTest {

    @Test
    fun allSyncStatesAndTrashedFlagObeyStrictUploadEligibilityBoundary() {
        val items = listOf(
            E2eFixtures.mediaItem("s-local", syncState = SyncState.LOCAL_ONLY),
            E2eFixtures.mediaItem("s-failed", syncState = SyncState.FAILED),
            E2eFixtures.mediaItem("s-queued", syncState = SyncState.QUEUED),
            E2eFixtures.mediaItem("s-uploading", syncState = SyncState.UPLOADING),
            E2eFixtures.mediaItem("s-backed", syncState = SyncState.BACKED_UP),
            E2eFixtures.mediaItem("s-cloud", localUri = null, syncState = SyncState.CLOUD_ONLY, telegramMessageId = 1L, telegramFileId = "f1"),
            E2eFixtures.mediaItem("s-downloading", localUri = null, syncState = SyncState.DOWNLOADING, telegramMessageId = 2L, telegramFileId = "f2"),
            E2eFixtures.mediaItem("s-trashed", syncState = SyncState.LOCAL_ONLY, isTrashed = true),
            E2eFixtures.mediaItem("s-no-uri", localUri = null, syncState = SyncState.LOCAL_ONLY)
        )

        val batches = BatchPlanner.planAllBatches(
            allMedia = items,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD),
            subBatchMaxFiles = 100
        )
        assertEquals(1, batches.size)
        assertEquals(
            setOf("s-local", "s-failed"),
            batches[0].selectedItems.map { it.id }.toSet()
        )
    }

    @Test
    fun exact100FileAnd101FileThresholdTransitionsFromOneToTwoSubBatches() {
        val items100 = (0 until 100).map { i ->
            E2eFixtures.mediaItem("f-$i", sizeBytes = 1024L * 1024L, dateTaken = 1_000_000L + i * 1_000L)
        }
        val batches100 = BatchPlanner.planAllBatches(
            allMedia = items100,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )
        assertEquals(1, batches100.size)
        assertEquals(100, batches100[0].selectedItems.size)

        val items101 = items100 + E2eFixtures.mediaItem("f-100", sizeBytes = 1024L * 1024L, dateTaken = 2_000_000L)
        val batches101 = BatchPlanner.planAllBatches(
            allMedia = items101,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )
        assertEquals(2, batches101.size)
        assertEquals(listOf(100, 1), batches101.map { it.selectedItems.size })
    }

    @Test
    fun single1500MiBVideoExceeding1GiBSubBatchCapGetsIsolatedWithoutDropOrInfiniteLoop() {
        val oneGiB = 1024L * 1024L * 1024L
        val hugeSupportedVideo = E2eFixtures.mediaItem(
            id = "huge-1500mb",
            fileName = "documentary.mp4",
            sizeBytes = 1500L * 1024L * 1024L, // > 1 GiB sub-batch cap, <= 2 GiB max limit
            dateTaken = 5_000L
        )
        val regularPhotos = (0 until 5).map { i ->
            E2eFixtures.mediaItem(
                id = "photo-$i",
                sizeBytes = 10L * 1024L * 1024L,
                dateTaken = 1_000L + i * 500L
            )
        }

        val batches = BatchPlanner.planAllBatches(
            allMedia = regularPhotos + hugeSupportedVideo,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = oneGiB
        )

        val allIds = batches.flatMap { b -> b.selectedItems.map { it.id } }
        assertEquals(6, allIds.size)
        assertEquals(6, allIds.toSet().size)
        assertTrue("1.5 GiB supported video must never be dropped", "huge-1500mb" in allIds)

        val hugeBatch = batches.first { b -> b.selectedItems.any { it.id == "huge-1500mb" } }
        assertEquals("Single >1 GiB file must sit alone in its sub-batch", 1, hugeBatch.selectedItems.size)
        assertEquals(1, hugeBatch.chunkedItemsCount)
        for (b in batches) {
            assertTrue(b.selectedItems.size == 1 || b.totalBytes <= oneGiB)
        }
    }

    @Test
    fun oversizeFileAbove2GiBExcludedAndCountedInSkippedUnsupportedOversizeCount() {
        val oversize = E2eFixtures.mediaItem(
            id = "oversize-1",
            fileName = "raw_8k.mov",
            sizeBytes = FileChunker.MAX_SUPPORTED_FILE_BYTES + 1L
        )
        val normal = E2eFixtures.mediaItem(
            id = "ok-1",
            sizeBytes = 5L * 1024L * 1024L
        )

        val singlePlan = BatchPlanner.plan(listOf(oversize, normal), BatchSelectionCriteria())
        assertEquals(listOf("ok-1"), singlePlan.selectedItems.map { it.id })
        assertEquals(1, singlePlan.skippedUnsupportedOversizeCount)

        val multiPlan = BatchPlanner.planAllBatches(listOf(oversize, normal), BatchSelectionCriteria())
        assertEquals(1, multiPlan.size)
        assertEquals(listOf("ok-1"), multiPlan[0].selectedItems.map { it.id })

        val oversizeOnly = BatchPlanner.planAllBatches(listOf(oversize), BatchSelectionCriteria())
        assertTrue("Oversize-only input must yield empty batch list", oversizeOnly.isEmpty())
    }

    @Test
    fun emptyOrZeroMatchCriteriaReturnsEmptyBatchListNotEmptyPlaceholderBatch() {
        assertTrue(BatchPlanner.planAllBatches(emptyList(), BatchSelectionCriteria()).isEmpty())

        val items = listOf(
            E2eFixtures.mediaItem("trashed-1", isTrashed = true),
            E2eFixtures.mediaItem("cam-1", bucketName = "Cámara", dateTaken = E2eFixtures.epochMillis(2025, 1, 10))
        )
        assertTrue(
            BatchPlanner.planAllBatches(
                items,
                BatchSelectionCriteria(bucketNames = setOf("Carpeta Inexistente"))
            ).isEmpty()
        )
        assertTrue(
            BatchPlanner.planAllBatches(
                items,
                BatchSelectionCriteria(
                    fromDateMillis = E2eFixtures.epochMillis(2025, 12, 1),
                    toDateMillis = E2eFixtures.epochMillis(2025, 12, 31)
                )
            ).isEmpty()
        )
    }

    @Test
    fun downloadDirectionSelectsOnlyCloudOnlyItemsAndPartitionsLargeCloudAlbums() {
        val cloudOnlyItems = (0 until 130).map { i ->
            E2eFixtures.mediaItem(
                id = "cloud-$i",
                localUri = null,
                syncState = SyncState.CLOUD_ONLY,
                telegramMessageId = 1000L + i,
                telegramFileId = "f-$i",
                sizeBytes = 3L * 1024L * 1024L,
                dateTaken = E2eFixtures.epochMillis(2025, 8, 1) + i * 1_000L
            )
        }
        val excluded = listOf(
            E2eFixtures.mediaItem("local-only", syncState = SyncState.LOCAL_ONLY),
            E2eFixtures.mediaItem(
                "backed-with-local",
                syncState = SyncState.BACKED_UP,
                telegramMessageId = 9999L,
                telegramFileId = "f-9999"
            )
        )

        val batches = BatchPlanner.planAllBatches(
            allMedia = cloudOnlyItems + excluded,
            criteria = BatchSelectionCriteria(direction = BatchDirection.DOWNLOAD),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )
        assertEquals(2, batches.size)
        assertEquals(listOf(100, 30), batches.map { it.selectedItems.size })
        val plannedIds = batches.flatMap { b -> b.selectedItems.map { it.id } }.toSet()
        assertEquals(cloudOnlyItems.map { it.id }.toSet(), plannedIds)
    }
}
