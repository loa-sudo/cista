package com.cista.app.e2e.tier1

import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaType
import com.cista.app.data.media.TelegramCaptionFormatter
import com.cista.app.data.telegram.CloudIndexSnapshot
import com.cista.app.data.telegram.CloudIndexedAlbum
import com.cista.app.data.telegram.CloudIndexedAlbumLink
import com.cista.app.data.telegram.CloudIndexedChunk
import com.cista.app.data.telegram.IndexCodec
import com.cista.app.data.telegram.TelegramBotApiClient
import com.cista.app.e2e.support.E2eFixtures
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset

/**
 * Tier 1 — F-E2E-7: Telegram Index Codec, Spanish HTML Captions & Bot API Transfer Feature Coverage.
 */
class T1_07_TelegramIndexAndCaptionsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun indexCodecRoundTripPreservesCloudOnlyThumbsDsiMarksAlbumsAndChunks() {
        val photo = E2eFixtures.cloudIndexedMedia(
            id = "m-photo-1",
            fileName = "playa_cista.jpg",
            telegramMessageId = 7001L,
            telegramFileId = "BQAC_7001",
            telegramThumbFileId = "THUMB_7001",
            dsiMark = DsiMark.CLOVER.name,
            dominantColor = DominantColorBucket.BLUE.name,
            aiLabelsCsv = "playa,mar,beach",
            tagsCsv = "vacaciones,caribe"
        )
        val chunkedVideo = E2eFixtures.cloudIndexedMedia(
            id = "m-video-1",
            fileName = "atardecer_4k.mp4",
            mimeType = "video/mp4",
            mediaType = MediaType.VIDEO.name,
            sizeBytes = 42L * 1024L * 1024L,
            telegramMessageId = 7002L,
            telegramFileId = null,
            telegramThumbFileId = "THUMB_7002",
            isChunked = true,
            chunkCount = 3,
            chunks = listOf(
                CloudIndexedChunk(1, 3, "chunk_f1", 7002L, 19_922_944L, "1".repeat(64)),
                CloudIndexedChunk(2, 3, "chunk_f2", 7003L, 19_922_944L, "2".repeat(64)),
                CloudIndexedChunk(3, 3, "chunk_f3", 7004L, 4_194_304L, "3".repeat(64))
            ),
            dsiMark = DsiMark.STAR.name,
            dominantColor = DominantColorBucket.ORANGE.name,
            aiLabelsCsv = "atardecer,sunset"
        )
        val snapshot = CloudIndexSnapshot(
            schemaVersion = 1,
            generatedAt = E2eFixtures.epochMillis(2025, 8, 26, 21, 0),
            items = listOf(photo, chunkedVideo),
            albums = listOf(CloudIndexedAlbum("alb-verano", "Verano 2025 · Caribe", 1_756_200_000_000L)),
            albumLinks = listOf(
                CloudIndexedAlbumLink("alb-verano", "m-photo-1"),
                CloudIndexedAlbumLink("alb-verano", "m-video-1")
            )
        )

        val encoded = IndexCodec.encodeGzip(snapshot)
        val decoded = IndexCodec.decodeGzip(encoded)

        assertEquals(snapshot, decoded)
        assertEquals("THUMB_7001", decoded.items[0].telegramThumbFileId)
        assertEquals("CLOVER", decoded.items[0].dsiMark)
        assertEquals(3, decoded.items[1].chunks.size)
        assertEquals("Verano 2025 · Caribe", decoded.albums.single().name)
        assertEquals(2, decoded.albumLinks.size)
    }

    @Test
    fun indexCodecGzipOutputHasValidMagicHeaderAndCompressesCatalog() {
        val items = (0 until 250).map { idx ->
            E2eFixtures.cloudIndexedMedia(
                id = "idx-$idx",
                fileName = "IMG_20250826_${idx.toString().padStart(4, '0')}.jpg",
                telegramMessageId = 10_000L + idx,
                telegramFileId = "BQACAgIAAxkBA_idx_$idx",
                telegramThumbFileId = "AAMCAgADGQE_idx_$idx",
                dsiMark = if (idx % 5 == 0) DsiMark.HEART.name else DsiMark.NONE.name
            )
        }
        val snapshot = CloudIndexSnapshot(generatedAt = 1_756_200_000_000L, items = items)
        val gzipped = IndexCodec.encodeGzip(snapshot)

        assertTrue("Gzip output must be at least 10 bytes", gzipped.size >= 10)
        assertEquals("Gzip magic byte 0 must be 0x1F", 0x1F, gzipped[0].toInt() and 0xFF)
        assertEquals("Gzip magic byte 1 must be 0x8B", 0x8B, gzipped[1].toInt() and 0xFF)

        // 250 JSON records are ~120+ KB raw; gzip must compress significantly (< 25 KB)
        assertTrue(
            "Expected strong gzip compression on 250 catalog entries, got ${gzipped.size} bytes",
            gzipped.size < 25_000
        )
        assertEquals(250, IndexCodec.decodeGzip(gzipped).items.size)
    }

    @Test
    fun telegramCaptionFormatterFormatsSpanishHtmlPhotoMetadataWithoutGpsByDefault() {
        val meta = E2eFixtures.richMetadata(
            fileName = "DSC_20250826.jpg",
            cameraMake = "Google",
            cameraModel = "Pixel 8 Pro",
            latitude = 10.48059,
            longitude = -66.90360
        )

        val caption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = meta,
            zoneId = ZoneOffset.UTC
        )

        assertTrue(caption.contains("<b>Metadatos de la foto</b>"))
        assertTrue(caption.contains("<code>DSC_20250826.jpg</code>"))
        assertTrue(caption.contains("Google"))
        assertTrue(caption.contains("Pixel 8 Pro"))
        assertTrue(caption.contains("#2025"))
        assertTrue(caption.contains("#2025_08"))
        assertFalse("GPS label must be omitted by default", caption.contains("Ubicación"))
        assertFalse("Latitude must NOT leak when includeGps=false", caption.contains("10.48059"))
        assertFalse("Longitude must NOT leak when includeGps=false", caption.contains("-66.90360"))
    }

    @Test
    fun telegramCaptionFormatterIncludesCoordinatesWhenGpsExplicitlyEnabled() {
        val meta = E2eFixtures.richMetadata(
            latitude = 40.41678,
            longitude = -3.70379
        )

        val caption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = meta,
            includeGps = true,
            zoneId = ZoneOffset.UTC
        )

        assertTrue(caption.contains("<b>Ubicación</b>"))
        assertTrue(caption.contains("40.41678, -3.70379"))
    }

    @Test
    fun telegramCaptionFormatterFormatsChunkedVideoPrimaryAndContinuationCaptions() {
        val meta = E2eFixtures.richMetadata(
            fileName = "concert_4k.mp4",
            mimeType = "video/mp4",
            mediaType = MediaType.VIDEO.name,
            sizeBytes = 58L * 1024L * 1024L,
            width = 3840,
            height = 2160,
            durationMs = 125_000L,
            frameRate = 60.0,
            bitrateBps = 28_500_000L,
            videoCodec = "HEVC",
            cameraMake = null,
            cameraModel = null,
            lensModel = null
        )

        val primary = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = meta,
            chunkInfo = 1 to 4,
            extraUserTags = listOf("concierto", "madrid"),
            zoneId = ZoneOffset.UTC
        )
        assertTrue(primary.contains("Parte 1/4"))
        assertTrue(primary.contains("<b>Metadatos del video</b>"))
        assertTrue(primary.contains("60.0 fps"))
        assertTrue(primary.contains("HEVC"))
        assertTrue(primary.contains("#video"))
        assertTrue(primary.contains("#concierto"))
        assertTrue(primary.length <= TelegramCaptionFormatter.MAX_CAPTION_LENGTH)

        val part2 = TelegramCaptionFormatter.formatContinuationPartCaption("concert_4k.mp4", 2, 4)
        assertTrue(part2.contains("Parte 2/4"))
        assertTrue(part2.contains("<code>concert_4k.mp4</code>"))
    }

    @Test
    fun telegramBotApiClientDownloadAndSendDocumentWorkOverMockWebServer() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val client = TelegramBotApiClient(baseUrl = server.url("/").toString().trimEnd('/'))
            val docBytes = E2eFixtures.deterministicBytes(4_096, seed = 0x1071L)
            val thumbBytes = E2eFixtures.deterministicBytes(512, seed = 0x1072L)
            val docFile = File(tempFolder.root, "upload_test.jpg").apply { writeBytes(docBytes) }
            val thumbFile = File(tempFolder.root, "thumb_test.jpg").apply { writeBytes(thumbBytes) }

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"ok":true,"result":{"message_id":4242,"chat":{"id":-100123,"type":"channel"},"document":{"file_id":"DOC_4242","file_name":"upload_test.jpg","thumbnail":{"file_id":"THUMB_4242"}}}}"""
                    )
            )

            val sent = client.sendDocument(
                token = "12345:TEST_TOKEN",
                chatId = "-100123",
                file = docFile,
                uploadFileName = "upload_test.jpg",
                mimeType = "image/jpeg",
                captionHtml = "<b>Foto</b>",
                thumbnailFile = thumbFile
            )
            assertEquals(4242L, sent.messageId)
            assertEquals("DOC_4242", sent.document?.fileId)

            val recordedUpload = server.takeRequest()
            val uploadBody = recordedUpload.body.readUtf8()
            assertTrue(
                "sendDocument with thumbnail must adhere to Telegram Bot API attach://thumb contract",
                uploadBody.contains("attach://thumb")
            )

            // Verify atomic downloadFile
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"ok":true,"result":{"file_id":"DOC_4242","file_size":4096,"file_path":"documents/upload_test.jpg"}}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(Buffer().write(docBytes))
            )

            val dest = File(tempFolder.root, "downloaded_test.jpg")
            client.downloadFile(token = "12345:TEST_TOKEN", fileId = "DOC_4242", destination = dest)
            assertTrue(dest.isFile)
            assertArrayEquals(docBytes, dest.readBytes())
        } finally {
            server.shutdown()
        }
    }
}
