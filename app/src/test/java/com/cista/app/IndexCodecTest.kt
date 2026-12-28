package com.cista.app

import com.cista.app.core.HumanErrorMapper
import com.cista.app.core.TelegramApiException
import com.cista.app.data.telegram.CloudIndexSnapshot
import com.cista.app.data.telegram.CloudIndexedAlbum
import com.cista.app.data.telegram.CloudIndexedAlbumLink
import com.cista.app.data.telegram.CloudIndexedChunk
import com.cista.app.data.telegram.CloudIndexedMedia
import com.cista.app.data.telegram.IndexCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexCodecTest {

    @Test
    fun `encodes and decodes gzip cloud index snapshot losslessly`() {
        val snapshot = CloudIndexSnapshot(
            schemaVersion = 1,
            generatedAt = 1766960000000L,
            items = listOf(
                CloudIndexedMedia(
                    id = "item-1",
                    fileName = "IMG_001.jpg",
                    mimeType = "image/jpeg",
                    mediaType = "PHOTO",
                    sizeBytes = 2_400_000L,
                    width = 3024,
                    height = 4032,
                    dateTaken = 1766950000000L,
                    dateAdded = 1766950000000L,
                    sha256 = "abc123",
                    telegramMessageId = 101L,
                    telegramFileId = "BQACAgEAAxk",
                    telegramThumbFileId = "AAMCAg",
                    isFavorite = true,
                    tagsCsv = "familia,verano"
                ),
                CloudIndexedMedia(
                    id = "item-2",
                    fileName = "VID_4K.mp4",
                    mimeType = "video/mp4",
                    mediaType = "VIDEO",
                    sizeBytes = 45_000_000L,
                    durationMs = 62_000L,
                    dateTaken = 1766951000000L,
                    dateAdded = 1766951000000L,
                    isChunked = true,
                    chunkCount = 3,
                    chunks = listOf(
                        CloudIndexedChunk(1, 3, "f1", 201L, 19_922_944L, "sha1"),
                        CloudIndexedChunk(2, 3, "f2", 202L, 19_922_944L, "sha2"),
                        CloudIndexedChunk(3, 3, "f3", 203L, 5_154_112L, "sha3")
                    )
                )
            ),
            albums = listOf(CloudIndexedAlbum("alb-1", "Viaje 2026", 1766952000000L)),
            albumLinks = listOf(CloudIndexedAlbumLink("alb-1", "item-1"))
        )

        val compressed = IndexCodec.encodeGzip(snapshot)
        val restored = IndexCodec.decodeGzip(compressed)

        assertEquals(snapshot, restored)
    }

    @Test
    fun `maps Telegram 429 and 401 errors to clear Spanish messages`() {
        val rateLimit = HumanErrorMapper.map(TelegramApiException(429, "Too Many Requests", retryAfterSeconds = 18))
        assertTrue(rateLimit.message.contains("18 segundos"))

        val authErr = HumanErrorMapper.map(TelegramApiException(401, "Unauthorized"))
        assertTrue(authErr.title.contains("Token"))
        assertTrue(authErr.suggestion.contains("@BotFather"))
    }
}
