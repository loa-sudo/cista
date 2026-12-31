package com.cista.app.e2e.tier2

import com.cista.app.core.HumanErrorMapper
import com.cista.app.core.TelegramApiException
import com.cista.app.data.media.TelegramCaptionFormatter
import com.cista.app.data.telegram.CloudIndexSnapshot
import com.cista.app.data.telegram.IndexCodec
import com.cista.app.data.telegram.TelegramBotApiClient
import com.cista.app.e2e.support.E2eFixtures
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.ZoneOffset
import java.util.zip.GZIPOutputStream

/**
 * Tier 2 — F-E2E-7: IndexCodec, Caption Formatter & Error Mapping Boundary & Negative Cases.
 */
class T2_07_IndexCodecAndCaptionBoundaryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun corruptTruncatedAndNonGzipBytesRejectedCleanlyByDecodeGzip() {
        // Non-gzip plain text
        try {
            IndexCodec.decodeGzip("not a gzip payload".toByteArray())
            fail("Expected exception for non-gzip bytes")
        } catch (_: Exception) {
            // Expected
        }

        // Empty byte array
        try {
            IndexCodec.decodeGzip(ByteArray(0))
            fail("Expected exception for empty gzip bytes")
        } catch (_: Exception) {
            // Expected
        }

        // Truncated valid gzip payload
        val valid = IndexCodec.encodeGzip(
            CloudIndexSnapshot(generatedAt = 1_756_200_000_000L, items = listOf(E2eFixtures.cloudIndexedMedia("x1")))
        )
        val truncated = valid.copyOf(valid.size / 2)
        try {
            IndexCodec.decodeGzip(truncated)
            fail("Expected exception for truncated gzip payload")
        } catch (_: Exception) {
            // Expected
        }
    }

    @Test
    fun emptySnapshotAndLegacyOrFutureJsonSchemasRoundTripSafely() {
        val emptySnap = CloudIndexSnapshot(schemaVersion = 1, generatedAt = 1_756_200_000_000L, items = emptyList())
        assertEquals(emptySnap, IndexCodec.decodeGzip(IndexCodec.encodeGzip(emptySnap)))

        // Simulate legacy v1.0.0 JSON missing v1.1.0+ fields AND future v2.0.0 extra unknown fields
        val compatJson = """
            {
              "schemaVersion": 1,
              "generatedAt": 1756200000000,
              "futureTopLevelField": "ignored-safely",
              "items": [
                {
                  "id": "legacy-1",
                  "fileName": "IMG_OLD.jpg",
                  "mimeType": "image/jpeg",
                  "mediaType": "PHOTO",
                  "sizeBytes": 123456,
                  "dateTaken": 1700000000000,
                  "dateAdded": 1700000005000,
                  "futureItemField": 999
                }
              ]
            }
        """.trimIndent()
        val gz = ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { it.write(compatJson.toByteArray(Charsets.UTF_8)) }
            bos.toByteArray()
        }

        val decoded = IndexCodec.decodeGzip(gz)
        assertEquals(1, decoded.items.size)
        assertEquals("legacy-1", decoded.items[0].id)
        assertEquals("NONE", decoded.items[0].dsiMark)
        assertEquals("", decoded.items[0].aiLabelsCsv)
    }

    @Test
    fun captionFormatterEscapesHtmlInjectionAcrossFilenameCameraLensAndContinuation() {
        val meta = E2eFixtures.richMetadata(
            fileName = """<script>alert("x")&</script>.jpg""",
            cameraMake = "Sony & <Co>",
            cameraModel = "A7 <IV>",
            lensModel = "35mm > f/1.4 & GM",
            iso = "100<max>"
        )

        val primary = TelegramCaptionFormatter.formatPrimaryCaption(meta, zoneId = ZoneOffset.UTC)
        assertFalse("Raw <script> tag must be HTML-escaped", primary.contains("<script>"))
        assertTrue(primary.contains("&lt;script&gt;alert(\"x\")&amp;&lt;/script&gt;.jpg"))
        assertTrue(primary.contains("Sony &amp; &lt;Co&gt;"))
        assertTrue(primary.contains("A7 &lt;IV&gt;"))
        assertTrue(primary.contains("35mm &gt; f/1.4 &amp; GM"))

        val cont = TelegramCaptionFormatter.formatContinuationPartCaption("<bad&name>.mp4", 2, 5)
        assertFalse(cont.contains("<bad&name>"))
        assertTrue(cont.contains("&lt;bad&amp;name&gt;.mp4"))
    }

    @Test
    fun captionFormatterEnforces1024CharHardCapWithEllipsisForMassiveMetadataAndTags() {
        val hugeName = "VACACIONES_".repeat(40) + ".jpg"
        val manyTags = (1..80).map { "etiqueta_super_larga_numero_$it" }
        val meta = E2eFixtures.richMetadata(fileName = hugeName)

        val caption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = meta,
            includeGps = true,
            extraUserTags = manyTags,
            zoneId = ZoneOffset.UTC
        )
        assertTrue(
            "Telegram HTML caption must never exceed 1024 chars (actual=${caption.length})",
            caption.length <= TelegramCaptionFormatter.MAX_CAPTION_LENGTH
        )
        assertEquals(TelegramCaptionFormatter.MAX_CAPTION_LENGTH, caption.length)
        assertTrue("Truncated caption must end with ellipsis", caption.endsWith("…"))
    }

    @Test
    fun captionFormatterHandlesGpsEnabledWithNullCoordsAndFlashBitmaskEdgeCases() {
        val noCoordsMeta = E2eFixtures.richMetadata(latitude = null, longitude = null, flashRaw = 0)
        val noCoordsCaption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = noCoordsMeta,
            includeGps = true,
            zoneId = ZoneOffset.UTC
        )
        assertFalse("Null coordinates must omit Ubicación even when includeGps=true", noCoordsCaption.contains("Ubicación"))
        assertTrue(noCoordsCaption.contains("Desactivado"))
        assertFalse(noCoordsCaption.contains("#con_flash"))

        val firedMeta = E2eFixtures.richMetadata(flashRaw = 25) // bit 0 set -> flash fired
        val firedCaption = TelegramCaptionFormatter.formatPrimaryCaption(firedMeta, zoneId = ZoneOffset.UTC)
        assertTrue(firedCaption.contains("Activado"))
        assertTrue(firedCaption.contains("#con_flash"))

        val invalidFlashMeta = E2eFixtures.richMetadata(flashRaw = -1)
        val invalidFlashCaption = TelegramCaptionFormatter.formatPrimaryCaption(invalidFlashMeta, zoneId = ZoneOffset.UTC)
        assertFalse(invalidFlashCaption.contains("💡 Flash:"))
    }

    @Test
    fun humanErrorMapperAndAtomicDownloadProtectAgainstTelegram429401403AndHttp500() = runTest {
        val err429 = HumanErrorMapper.map(TelegramApiException(429, "Too Many Requests", retryAfterSeconds = 45))
        assertTrue(err429.message.contains("45"))

        val err401 = HumanErrorMapper.map(TelegramApiException(401, "Unauthorized"))
        assertTrue(err401.title.contains("Token", ignoreCase = true))

        val err403 = HumanErrorMapper.map(TelegramApiException(403, "not enough rights"))
        assertTrue(err403.title.contains("permisos", ignoreCase = true))

        val errNet = HumanErrorMapper.map(UnknownHostException("api.telegram.org"))
        assertTrue(errNet.title.contains("conexión", ignoreCase = true))

        val errTimeout = HumanErrorMapper.map(SocketTimeoutException("read timed out"))
        assertTrue(errTimeout.title.contains("lenta", ignoreCase = true))

        // MockWebServer: HTTP 500 during downloadFile must throw TelegramApiException and NOT leave partial file
        val server = MockWebServer()
        server.start()
        try {
            val client = TelegramBotApiClient(baseUrl = server.url("/").toString().trimEnd('/'))
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"ok":true,"result":{"file_id":"F_FAIL","file_size":4096,"file_path":"documents/fail.jpg"}}""")
            )
            server.enqueue(MockResponse().setResponseCode(500).setBody("Internal Server Error"))

            val dest = File(tempFolder.root, "must_not_exist_on_500.jpg")
            var threw = false
            try {
                client.downloadFile("123:TOK", "F_FAIL", dest)
            } catch (ex: TelegramApiException) {
                threw = ex.errorCode == 500
            }
            assertTrue("Expected TelegramApiException(500) on failed file download", threw)
            assertFalse("Destination file must not exist after failed HTTP 500 download", dest.exists())
        } finally {
            server.shutdown()
        }
    }
}
