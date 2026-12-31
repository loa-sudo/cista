package com.cista.app.e2e.tier4

import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.PreviewStorageManager
import com.cista.app.data.media.TelegramCaptionFormatter
import com.cista.app.data.telegram.CloudIndexSnapshot
import com.cista.app.data.telegram.CloudIndexedChunk
import com.cista.app.data.telegram.CloudIndexedMedia
import com.cista.app.data.telegram.FileChunker
import com.cista.app.data.telegram.IndexCodec
import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.AlbumStripSlot
import com.cista.app.domain.batch.BatchManager
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.JvmStorageContext
import com.cista.app.e2e.support.RepoPaths
import com.cista.app.e2e.support.ThemeReflector
import com.cista.app.e2e.support.ThemeReflector.argbLong
import com.cista.app.ui.theme.WcagContrast
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

/**
 * Tier 4 — End-to-End Application Journey #1:
 * Full 540-photo + >20 MiB 4K video vacation album lifecycle across multi-batch upload, streaming
 * chunking, privacy-safe Spanish HTML captions, incremental gzip index checkpoints, Free Up Space
 * with dual-tier preview LRU enforcement, Nintendo DSi Modo Mesa browsing, WCAG Dark/OLED check,
 * chunked video SHA-256 restore, and Release APK verification.
 */
class T4_01_VacationAlbumFullLifecycleE2eTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun vacationAlbum540PhotosAnd4kVideoFullLifecycleEndToEnd() = runTest {
        // 1. Verify v1.2.0 default user experience configuration
        val config = CistaConfig()
        assertEquals(CistaThemePreset.STUDIO_NEUTRAL, config.themePreset)
        assertEquals(AlbumViewMode.MESA, config.albumDefaultViewMode)
        assertEquals(300, config.hdPreviewBudgetMb)
        assertEquals("cista_transfer_queue", BatchManager.UNIQUE_TRANSFER_QUEUE)

        // 2. Build 540-photo + 42 MiB 4K video vacation album and plan full-album multi-batch upload
        val albumName = "Vacaciones 2025"
        val album = E2eFixtures.vacationAlbumDataset(photoCount = 540, include4kVideo = true, bucketName = albumName)
        assertEquals(541, album.size)

        val subBatches = BatchPlanner.planAllBatches(
            allMedia = album,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                bucketNames = setOf(albumName)
            ),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )
        assertEquals("541 items must split into 6 sequential sub-batches", 6, subBatches.size)
        assertEquals(listOf(100, 100, 100, 100, 100, 41), subBatches.map { it.selectedItems.size })
        assertEquals("Exactly one >20 MiB 4K video requires chunking", 1, subBatches.sumOf { it.chunkedItemsCount })
        val plannedIds = subBatches.flatMap { b -> b.selectedItems.map { it.id } }
        assertEquals(541, plannedIds.toSet().size)

        // 3. Stream-chunk >20 MiB 4K video (21 MiB real streaming payload), format privacy-safe captions & checkpoint index
        val videoWorkDir = tempFolder.newFolder("vac_chunk_work")
        val videoRemoteStore = tempFolder.newFolder("vac_telegram_store")
        val realVideoBytes = 21L * 1024L * 1024L
        val expectedVideoSha = E2eFixtures.sha256Hex(E2eFixtures.deterministicInputStream(realVideoBytes, seed = 0x4011L))
        val uploadedVideoParts = mutableListOf<File>()
        val indexedChunks = mutableListOf<CloudIndexedChunk>()

        FileChunker.splitStreaming(
            E2eFixtures.deterministicInputStream(realVideoBytes, seed = 0x4011L),
            "VAC_20250826_SUNSET_4K.mp4",
            realVideoBytes,
            videoWorkDir,
            FileChunker.DEFAULT_CHUNK_SIZE_BYTES
        ) { partIndex, totalParts, partFile, partSha256 ->
            assertEquals(2, totalParts)
            assertEquals(E2eFixtures.sha256Hex(partFile), partSha256)
            val storedPart = File(videoRemoteStore, "tg_part_$partIndex.bin")
            partFile.copyTo(storedPart, overwrite = true)
            uploadedVideoParts.add(storedPart)
            indexedChunks.add(
                CloudIndexedChunk(
                    partIndex = partIndex,
                    totalParts = totalParts,
                    fileId = "TG_CHUNK_$partIndex",
                    messageId = 80_000L + partIndex,
                    sizeBytes = storedPart.length(),
                    partSha256 = partSha256
                )
            )
        }
        assertTrue("Streaming chunker must leave zero temp files", videoWorkDir.listFiles().orEmpty().isEmpty())

        val videoCaption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = E2eFixtures.richMetadata(
                fileName = "VAC_20250826_SUNSET_4K.mp4",
                mimeType = "video/mp4",
                mediaType = MediaType.VIDEO.name,
                sizeBytes = realVideoBytes,
                width = 3840,
                height = 2160,
                durationMs = 92_000L,
                latitude = 11.84921,
                longitude = -66.67891
            ),
            includeGps = config.includeGpsInCaption,
            chunkInfo = 1 to 2,
            zoneId = ZoneOffset.UTC
        )
        assertTrue(videoCaption.contains("Parte 1/2"))
        assertFalse("GPS must remain stripped by default", videoCaption.contains("11.84921"))

        // Incremental index checkpoints per sub-batch
        val indexedById = linkedMapOf<String, CloudIndexedMedia>()
        var latestIndexBytes = ByteArray(0)
        var msgIdSeq = 50_000L
        for (batch in subBatches) {
            for (item in batch.selectedItems) {
                msgIdSeq++
                val is4k = item.id == "vac-video-4k-0001"
                indexedById[item.id] = E2eFixtures.cloudIndexedMedia(
                    id = item.id,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    mediaType = item.mediaType.name,
                    sizeBytes = if (is4k) realVideoBytes else item.sizeBytes,
                    dateTaken = item.dateTaken,
                    bucketName = item.bucketName,
                    sha256 = if (is4k) expectedVideoSha else E2eFixtures.sha256Hex(item.id.toByteArray()),
                    telegramMessageId = msgIdSeq,
                    telegramFileId = if (is4k) null else "TG_DOC_$msgIdSeq",
                    telegramThumbFileId = "TG_THUMB_$msgIdSeq",
                    isChunked = is4k,
                    chunkCount = if (is4k) 2 else 1,
                    chunks = if (is4k) indexedChunks else emptyList(),
                    dsiMark = item.dsiMark.name
                )
            }
            latestIndexBytes = IndexCodec.encodeGzip(
                CloudIndexSnapshot(generatedAt = E2eFixtures.epochMillis(2025, 8, 27), items = indexedById.values.toList())
            )
        }
        val decodedFinalIndex = IndexCodec.decodeGzip(latestIndexBytes)
        assertEquals(541, decodedFinalIndex.items.size)

        // 4. Free Up Space: persist dual-tier previews in noBackupFilesDir, apply LRU cap, transition to CLOUD_ONLY
        val storage = PreviewStorageManager(JvmStorageContext(tempFolder.newFolder("vac_storage")))
        val baseMtime = 1_756_200_000_000L
        val cloudOnlyAlbum = album.mapIndexed { idx, item ->
            val thumb = File(storage.thumbsDir, "${item.id}.jpg").apply {
                writeBytes(ByteArray(1_024) { (idx % 127).toByte() })
                setLastModified(baseMtime + idx * 10_000L)
            }
            val hdPreview = File(storage.hdPreviewsDir, "${item.id}.webp").apply {
                writeBytes(ByteArray(4_096) { (idx % 127).toByte() })
                setLastModified(baseMtime + idx * 10_000L)
            }
            item.copy(
                localUri = null,
                mediaStoreId = null,
                syncState = SyncState.CLOUD_ONLY,
                telegramMessageId = indexedById[item.id]!!.telegramMessageId,
                telegramFileId = indexedById[item.id]!!.telegramFileId,
                telegramThumbFileId = indexedById[item.id]!!.telegramThumbFileId,
                isChunked = item.id == "vac-video-4k-0001",
                chunkCount = if (item.id == "vac-video-4k-0001") 2 else 1,
                localThumbPath = thumb.absolutePath,
                localHdPreviewPath = hdPreview.absolutePath
            )
        }
        // Apply scaled LRU cap (400 KB) on HD previews -> evicts oldest HD previews while keeping ALL 541 320px thumbs!
        val evictedHd = storage.evictLruIfNeeded(storage.hdPreviewsDir, 400_000L)
        assertTrue("Expected oldest HD previews to be evicted under cap", evictedHd > 400)
        assertEquals("All 541 320px thumbs must survive HD LRU eviction", 541, storage.thumbsDir.listFiles().orEmpty().size)

        // 5. Browse freed 541-item album in Nintendo DSi Modo Mesa
        val slots = AlbumStripBuilder.build(cloudOnlyAlbum, ZoneOffset.UTC)
        val milestones = slots.filterIsInstance<AlbumStripSlot.DateMilestone>()
        assertEquals("12 vacation days must produce 12 inline Date Milestone tiles", 12, milestones.size)
        assertEquals(541, milestones.sumOf { it.itemCountOnDay })
        assertEquals(slots.size, slots.map { it.slotKey }.toSet().size)
        assertEquals(1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 0))
        assertEquals(slots.size - 1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 540))
        assertEquals(1, AlbumStripBuilder.nextMediaIndex(0, cloudOnlyAlbum.size))
        assertEquals(539, AlbumStripBuilder.prevMediaIndex(540, cloudOnlyAlbum.size))

        // 6. Verify OLED & Dark theme WCAG contrast compliance during nighttime browsing
        val oled = ThemeReflector.findOledDarkScheme()
        assertNotNull(oled)
        assertEquals(0xFF000000L, oled!!.scheme.background.argbLong())
        assertTrue(WcagContrast.contrastRatio(oled.scheme.onSurface.argbLong(), oled.scheme.surface.argbLong()) >= 4.5)
        assertTrue(WcagContrast.contrastRatio(oled.scheme.outline.argbLong(), oled.scheme.surface.argbLong()) >= 3.0)

        // 7. Restore >20 MiB 4K video from Telegram chunks & verify exact SHA-256 integrity
        val restoredVideo = File(tempFolder.root, "restored_VAC_20250826_SUNSET_4K.mp4")
        FileChunker.reassemble(uploadedVideoParts, restoredVideo, expectedFullSha256 = expectedVideoSha)
        assertEquals(realVideoBytes, restoredVideo.length())
        assertEquals(expectedVideoSha, E2eFixtures.sha256Hex(restoredVideo))

        // 8. Verify release APK gate when not explicitly skipped in pre-M6 mode
        if (!RepoPaths.isApkBinaryCheckSkipped()) {
            val apkViolations = RepoPaths.verifyLiveReleaseApk()
            assertTrue("Release APK verification failed:\n${apkViolations.joinToString("\n")}", apkViolations.isEmpty())
        }
    }
}
