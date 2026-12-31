package com.cista.app.e2e.tier4

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.telegram.CloudIndexSnapshot
import com.cista.app.data.telegram.CloudIndexedAlbum
import com.cista.app.data.telegram.CloudIndexedAlbumLink
import com.cista.app.data.telegram.CloudIndexedChunk
import com.cista.app.data.telegram.FileChunker
import com.cista.app.data.telegram.IndexCodec
import com.cista.app.data.telegram.TelegramBotApiClient
import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.SpanishLabelTranslator
import com.cista.app.domain.search.VisualSearchEngine
import com.cista.app.e2e.support.E2eFixtures
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.time.ZoneOffset

/**
 * Tier 4 — End-to-End Application Journey #2:
 * Clean-install v1.1.0 -> signed release v1.2.0 recovery from pinned Telegram `cista-index.json.gz`,
 * Spanish ML label + DSi search, Modo Mesa browsing, selective virtual album download, and chunked
 * video SHA-256 verification.
 */
class T4_02_CleanInstallIndexRestoreE2eTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cleanInstallRestores200ItemTelegramIndexSearchesAndDownloadsVirtualAlbum() = runTest {
        // 1. Prepare a real chunked video payload & 199 photos representing prior v1.1.0 backups
        val videoPayload = E2eFixtures.deterministicBytes(size = 240_000, seed = 0x4021L)
        val videoWorkDir = tempFolder.newFolder("old_device_chunks")
        val (videoFullSha, videoParts) = FileChunker.splitStream(
            input = ByteArrayInputStream(videoPayload),
            originalFileName = "graduacion_4k.mp4",
            totalSizeBytes = videoPayload.size.toLong(),
            workDir = videoWorkDir,
            chunkSizeBytes = 90_000L
        )
        assertEquals(3, videoParts.size)

        val dogLabels = SpanishLabelTranslator.expandToSpanishAndOriginal("dog").joinToString(",")
        val indexedItems = (0 until 199).map { idx ->
            val day = 1 + (idx / 20)
            E2eFixtures.cloudIndexedMedia(
                id = "restored-$idx",
                fileName = "IMG_202507${day.toString().padStart(2, '0')}_$idx.jpg",
                dateTaken = E2eFixtures.epochMillis(2025, 7, day, hour = 10 + (idx % 10)),
                telegramMessageId = 20_000L + idx,
                telegramFileId = "DOC_$idx",
                telegramThumbFileId = "THUMB_$idx",
                dsiMark = when {
                    idx < 15 -> DsiMark.HEART.name
                    idx < 30 -> DsiMark.CLOVER.name
                    else -> DsiMark.NONE.name
                },
                dominantColor = if (idx < 15) DominantColorBucket.GREEN.name else DominantColorBucket.BLUE.name,
                aiLabelsCsv = if (idx < 15) dogLabels else "paisaje,cielo"
            )
        } + E2eFixtures.cloudIndexedMedia(
            id = "restored-video-200",
            fileName = "graduacion_4k.mp4",
            mimeType = "video/mp4",
            mediaType = MediaType.VIDEO.name,
            sizeBytes = videoPayload.size.toLong(),
            dateTaken = E2eFixtures.epochMillis(2025, 7, 12, 19, 30),
            sha256 = videoFullSha,
            telegramMessageId = 20_500L,
            telegramFileId = null,
            telegramThumbFileId = "THUMB_VID_200",
            isChunked = true,
            chunkCount = 3,
            chunks = videoParts.map { p ->
                CloudIndexedChunk(p.partIndex, p.totalParts, "CHUNK_F_${p.partIndex}", 20_500L + p.partIndex, p.sizeBytes, p.sha256)
            },
            dsiMark = DsiMark.STAR.name,
            dominantColor = DominantColorBucket.ORANGE.name,
            aiLabelsCsv = "familia,fiesta"
        )

        val familyAlbumIds = (0 until 15).map { "restored-$it" } + "restored-video-200"
        val originalSnapshot = CloudIndexSnapshot(
            schemaVersion = 1,
            generatedAt = E2eFixtures.epochMillis(2025, 8, 26, 22, 0),
            items = indexedItems,
            albums = listOf(CloudIndexedAlbum("alb-familia", "Familia & Mascotas", 1_756_000_000_000L)),
            albumLinks = familyAlbumIds.map { CloudIndexedAlbumLink("alb-familia", it) }
        )
        val pinnedGzipBytes = IndexCodec.encodeGzip(originalSnapshot)

        // 2. Fresh v1.2.0 install downloads pinned cista-index.json.gz via TelegramBotApiClient
        val server = MockWebServer()
        server.start()
        val downloadedIndexFile = File(tempFolder.root, "cista-index.json.gz")
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"ok":true,"result":{"file_id":"PINNED_IDX","file_size":${pinnedGzipBytes.size},"file_path":"documents/cista-index.json.gz"}}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(Buffer().write(pinnedGzipBytes))
            )

            val client = TelegramBotApiClient(baseUrl = server.url("/").toString().trimEnd('/'))
            client.downloadFile("123:CLEAN_INSTALL_TOKEN", "PINNED_IDX", downloadedIndexFile)
        } finally {
            server.shutdown()
        }

        // 3. Decode snapshot & reconstruct CLOUD_ONLY gallery on new device
        val restoredSnap = IndexCodec.decodeGzip(downloadedIndexFile.readBytes())
        assertEquals(200, restoredSnap.items.size)
        assertEquals(1, restoredSnap.albums.size)

        val gallery = restoredSnap.items.map { c ->
            E2eFixtures.mediaItem(
                id = c.id,
                fileName = c.fileName,
                mimeType = c.mimeType,
                mediaType = MediaType.valueOf(c.mediaType),
                sizeBytes = c.sizeBytes,
                dateTaken = c.dateTaken,
                dateAdded = c.dateAdded,
                localUri = null,
                syncState = SyncState.CLOUD_ONLY,
                sha256 = c.sha256,
                telegramMessageId = c.telegramMessageId,
                telegramFileId = c.telegramFileId,
                telegramThumbFileId = c.telegramThumbFileId,
                isChunked = c.isChunked,
                chunkCount = c.chunkCount,
                dsiMark = DsiMark.valueOf(c.dsiMark),
                dominantColor = c.dominantColor,
                aiLabelsCsv = c.aiLabelsCsv
            )
        }

        // 4. Search restored cloud-only library in Spanish ("perro") + HEART mark
        val foundDogs = VisualSearchEngine.filter(
            items = gallery,
            filters = AdvancedSearchFilters(query = "perro", onlyCloudOnly = true, dsiMark = DsiMark.HEART),
            nowMillis = E2eFixtures.epochMillis(2025, 8, 27),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(15, foundDogs.size)

        // 5. Open virtual album in Modo Mesa & plan selective download for its 16 items
        val virtualAlbumSet = restoredSnap.albumLinks.map { it.mediaId }.toSet()
        val albumItems = gallery.filter { it.id in virtualAlbumSet }.sortedByDescending { it.dateTaken }
        val mesaSlots = AlbumStripBuilder.build(albumItems, ZoneOffset.UTC)
        assertEquals(mesaSlots.size, mesaSlots.map { it.slotKey }.toSet().size)
        assertTrue(AlbumStripBuilder.slotIndexForMediaIndex(mesaSlots, 0) >= 1)

        val downloadBatches = BatchPlanner.planAllBatches(
            allMedia = gallery,
            criteria = BatchSelectionCriteria(direction = BatchDirection.DOWNLOAD, explicitIds = virtualAlbumSet),
            subBatchMaxFiles = 100
        )
        assertEquals(1, downloadBatches.size)
        assertEquals(16, downloadBatches[0].selectedItems.size)

        // 6. Reassemble restored 3-part video and verify byte-exact SHA-256
        val restoredVideoOut = File(tempFolder.root, "restored_graduacion_4k.mp4")
        FileChunker.reassemble(videoParts.map { it.file }, restoredVideoOut, expectedFullSha256 = videoFullSha)
        assertArrayEquals(videoPayload, restoredVideoOut.readBytes())
    }
}
