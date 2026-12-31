package com.cista.app.e2e.tier3

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.PreviewStorageManager
import com.cista.app.data.media.TelegramCaptionFormatter
import com.cista.app.data.telegram.FileChunker
import com.cista.app.domain.batch.BackupScheduleWindow
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.VisualSearchEngine
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.JvmStorageContext
import com.cista.app.e2e.support.RoomMigrationHarness
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.time.ZoneOffset

/**
 * Tier 3 — Pairwise Cross-Feature Combinations: Multi-Batch × Chunker × Preview LRU × Room v3 × Captions × Schedule.
 */
class T3_02_BatchChunkerPreviewPairsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun multiBatchPlannerAndStreamingChunkerOnMixedPhotosAnd4kVideosPair() = runTest {
        // F-E2E-4 x F-E2E-5: Plan mixed album, stream-chunk only >20 MiB videos, reassemble with SHA-256
        val photos = (0 until 12).map { i ->
            E2eFixtures.mediaItem("p-$i", sizeBytes = 4L * 1024L * 1024L, dateTaken = 10_000L + i * 100L)
        }
        val video4k = E2eFixtures.mediaItem(
            id = "v-4k",
            fileName = "beach_4k.mp4",
            mimeType = "video/mp4",
            mediaType = MediaType.VIDEO,
            sizeBytes = 21L * 1024L * 1024L,
            dateTaken = 20_000L
        )
        val batches = BatchPlanner.planAllBatches(
            allMedia = photos + video4k,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD),
            subBatchMaxFiles = 10,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )
        assertEquals(2, batches.size)
        assertEquals(1, batches.sumOf { it.chunkedItemsCount })

        val chunkTargets = batches.flatMap { it.selectedItems }.filter { FileChunker.needsChunking(it.sizeBytes) }
        assertEquals(listOf("v-4k"), chunkTargets.map { it.id })

        val workDir = tempFolder.newFolder("t3_chunk_work")
        val stagingDir = tempFolder.newFolder("t3_chunk_stage")
        val savedParts = mutableListOf<File>()
        val payloadSize = video4k.sizeBytes
        val expectedSha = E2eFixtures.sha256Hex(E2eFixtures.deterministicInputStream(payloadSize, seed = 0x3021L))

        FileChunker.splitStreaming(
            E2eFixtures.deterministicInputStream(payloadSize, seed = 0x3021L),
            video4k.fileName,
            payloadSize,
            workDir,
            FileChunker.DEFAULT_CHUNK_SIZE_BYTES
        ) { partIndex, totalParts, partFile, partSha256 ->
            assertEquals(2, totalParts)
            assertEquals(E2eFixtures.sha256Hex(partFile), partSha256)
            val copy = File(stagingDir, "p$partIndex.bin")
            partFile.copyTo(copy, overwrite = true)
            savedParts.add(copy)
        }

        val restored = File(tempFolder.root, "t3_restored_4k.mp4")
        FileChunker.reassemble(savedParts, restored, expectedFullSha256 = expectedSha)
        assertEquals(expectedSha, E2eFixtures.sha256Hex(restored))
        assertTrue(workDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun multiBatchUploadAndPreviewStorageLruCapPair() {
        // F-E2E-4 x F-E2E-6: Uploading 20-item multi-batch generates HD previews & enforces LRU cap preserving latest items
        val ctx = JvmStorageContext(tempFolder.newFolder("t3_batch_lru"))
        val storage = PreviewStorageManager(ctx)
        val items = (0 until 20).map { i ->
            E2eFixtures.mediaItem("b-$i", sizeBytes = 3L * 1024L * 1024L, dateTaken = 100_000L + i * 1_000L)
        }

        val batches = BatchPlanner.planAllBatches(items, BatchSelectionCriteria(), subBatchMaxFiles = 8)
        assertEquals(listOf(8, 8, 4), batches.map { it.selectedItems.size })

        val baseTime = 1_755_000_000_000L
        var order = 0
        val created = mutableListOf<File>()
        for (batch in batches) {
            for (item in batch.selectedItems) {
                val f = File(storage.hdPreviewsDir, "${item.id}.webp").apply {
                    writeBytes(ByteArray(10_000) { (order % 127).toByte() })
                    setLastModified(baseTime + order * 10_000L)
                }
                created.add(f)
                order++
            }
            // Enforce tight 100 KB cap after each sub-batch
            storage.evictLruIfNeeded(storage.hdPreviewsDir, 100_000L)
        }

        val surviving = storage.hdPreviewsDir.listFiles().orEmpty()
        assertEquals(10, surviving.size)
        assertTrue(surviving.sumOf { it.length() } <= 100_000L)
        // Newest 10 generated previews survive; oldest 10 were evicted
        created.take(10).forEach { assertFalse("${it.name} should have been evicted", it.exists()) }
        created.takeLast(10).forEach { assertTrue("${it.name} should have survived", it.exists()) }
    }

    @Test
    fun multiBatchSessionRoomV3EntityAndChunkedBulkDaoPair() = runTest {
        // F-E2E-4 x F-E2E-9: 550-item album -> 6 sub-batches mapped to BatchSessionEntity + BatchJobEntity + >500 DAO bulk chunking
        val album = (0 until 550).map { i ->
            E2eFixtures.mediaItem("sess-item-$i", bucketName = "Europa", sizeBytes = 2L * 1024L * 1024L, dateTaken = 1_000_000L + i * 500L)
        }
        val subBatches = BatchPlanner.planAllBatches(
            allMedia = album,
            criteria = BatchSelectionCriteria(bucketNames = setOf("Europa")),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )
        assertEquals(6, subBatches.size)

        val session = E2eFixtures.batchSession(
            id = "sess-europa",
            title = "Europa",
            status = BatchSessionStatus.RUNNING,
            totalBatches = subBatches.size,
            totalItems = album.size,
            totalBytes = subBatches.sumOf { it.totalBytes }
        )
        val jobs = subBatches.mapIndexed { idx, planned ->
            E2eFixtures.batchJob(
                id = "job-europa-${idx + 1}",
                title = "Europa (Lote ${idx + 1}/${subBatches.size})",
                status = if (idx == 0) BatchStatus.RUNNING else BatchStatus.IDLE,
                totalItems = planned.selectedItems.size,
                totalBytes = planned.totalBytes,
                sessionId = session.id,
                batchIndex = idx + 1,
                totalBatchesInSession = subBatches.size
            )
        }
        assertEquals(listOf(1, 2, 3, 4, 5, 6), jobs.map { it.batchIndex })
        assertTrue(jobs.all { it.sessionId == "sess-europa" && it.totalBatchesInSession == 6 })

        val recorder = RoomMigrationHarness.ChunkedMediaDaoRecorder()
        val allIds = subBatches.flatMap { b -> b.selectedItems.map { it.id } }
        recorder.dao.updateSyncStateBatch(allIds, SyncState.QUEUED, null)
        assertEquals(listOf(500, 50), recorder.calls.map { it.ids.size })
        assertEquals(allIds, recorder.calls.flatMap { it.ids })
    }

    @Test
    fun streamingChunkerAndHtmlEscapedTelegramCaptionsPair() = runTest {
        // F-E2E-5 x F-E2E-7: Streaming 3-part video generates exact 1/3 primary & 2/3, 3/3 continuation HTML captions
        val fileName = "viaje_<2025>&sol.mp4"
        val payload = E2eFixtures.deterministicBytes(size = 150_000, seed = 0x3022L)
        val workDir = tempFolder.newFolder("t3_chunk_captions")
        val meta = E2eFixtures.richMetadata(
            fileName = fileName,
            mimeType = "video/mp4",
            mediaType = MediaType.VIDEO.name,
            sizeBytes = payload.size.toLong(),
            durationMs = 60_000L,
            latitude = 10.5,
            longitude = -66.9
        )
        val captions = mutableListOf<String>()

        FileChunker.splitStreaming(
            ByteArrayInputStream(payload),
            fileName,
            payload.size.toLong(),
            workDir,
            50_000L
        ) { partIndex, totalParts, _, _ ->
            val caption = if (partIndex == 1) {
                TelegramCaptionFormatter.formatPrimaryCaption(
                    meta = meta,
                    includeGps = false,
                    chunkInfo = partIndex to totalParts,
                    zoneId = ZoneOffset.UTC
                )
            } else {
                TelegramCaptionFormatter.formatContinuationPartCaption(fileName, partIndex, totalParts)
            }
            captions.add(caption)
        }

        assertEquals(3, captions.size)
        assertTrue(captions[0].contains("Parte 1/3"))
        assertTrue(captions[0].contains("viaje_&lt;2025&gt;&amp;sol.mp4"))
        assertFalse(captions[0].contains("Ubicación"))
        assertTrue(captions[1].contains("Parte 2/3") && captions[1].contains("&lt;2025&gt;&amp;sol.mp4"))
        assertTrue(captions[2].contains("Parte 3/3") && captions[2].contains("&lt;2025&gt;&amp;sol.mp4"))
        assertTrue(captions.all { it.length <= TelegramCaptionFormatter.MAX_CAPTION_LENGTH })
    }

    @Test
    fun cloudOnlyStorageTransitionAndVisualSearchFilteringPair() {
        // F-E2E-6 x F-E2E-8: Freed CLOUD_ONLY items with local HD preview stay searchable by state, color & AI labels
        val ctx = JvmStorageContext(tempFolder.newFolder("t3_cloud_search"))
        val storage = PreviewStorageManager(ctx)
        val hdPreview = File(storage.hdPreviewsDir, "sunset-1.webp").apply { writeBytes(ByteArray(58_000)) }

        val freed = E2eFixtures.mediaItem(
            id = "sunset-1",
            fileName = "playa_roques.jpg",
            localUri = null,
            syncState = SyncState.CLOUD_ONLY,
            telegramMessageId = 301L,
            telegramFileId = "DOC_301",
            telegramThumbFileId = "TH_301",
            localHdPreviewPath = hdPreview.absolutePath,
            dsiMark = DsiMark.STAR,
            dominantColor = DominantColorBucket.BLUE.name,
            aiLabelsCsv = "playa,mar,beach"
        )
        val local = E2eFixtures.mediaItem(
            id = "local-2",
            syncState = SyncState.LOCAL_ONLY,
            dominantColor = DominantColorBucket.BLUE.name,
            aiLabelsCsv = "playa,mar"
        )

        val found = VisualSearchEngine.filter(
            items = listOf(freed, local),
            filters = AdvancedSearchFilters(
                query = "playa",
                onlyCloudOnly = true,
                colorBucket = DominantColorBucket.BLUE,
                dsiMark = DsiMark.STAR
            ),
            nowMillis = E2eFixtures.epochMillis(2025, 8, 28),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("sunset-1"), found.map { it.id })
        assertTrue(File(found.single().localHdPreviewPath!!).isFile)
    }

    @Test
    fun overnightAutoBackupScheduleAndMultiBatchFolderDedupPair() {
        // F-E2E-8 x F-E2E-4: Inside 23:00-06:00 window, folder planner excludes QUEUED & BACKED_UP items cleanly
        assertTrue(BackupScheduleWindow.isWithinWindow(23 * 60 + 30, 23 * 60, 6 * 60))
        assertTrue(BackupScheduleWindow.isWithinWindow(2 * 60, 23 * 60, 6 * 60))
        assertFalse(BackupScheduleWindow.isWithinWindow(14 * 60, 23 * 60, 6 * 60))

        val folderMedia = listOf(
            E2eFixtures.mediaItem("new-1", bucketName = "Cámara", syncState = SyncState.LOCAL_ONLY),
            E2eFixtures.mediaItem("new-2", bucketName = "Cámara", syncState = SyncState.FAILED),
            E2eFixtures.mediaItem("already-queued", bucketName = "Cámara", syncState = SyncState.QUEUED),
            E2eFixtures.mediaItem("already-done", bucketName = "Cámara", syncState = SyncState.BACKED_UP),
            E2eFixtures.mediaItem("other-folder", bucketName = "Capturas", syncState = SyncState.LOCAL_ONLY)
        )

        val batches = BatchPlanner.planAllBatches(
            allMedia = folderMedia,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                bucketNames = setOf("Cámara")
            )
        )
        assertEquals(1, batches.size)
        assertEquals(setOf("new-1", "new-2"), batches[0].selectedItems.map { it.id }.toSet())
    }
}
