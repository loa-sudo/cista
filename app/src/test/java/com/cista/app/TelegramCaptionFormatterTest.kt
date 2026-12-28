package com.cista.app

import com.cista.app.data.local.MediaType
import com.cista.app.data.media.RichMediaMetadata
import com.cista.app.data.media.TelegramCaptionFormatter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class TelegramCaptionFormatterTest {

    private val samplePhoto = RichMediaMetadata(
        fileName = "20241222_123852.jpg",
        mimeType = "image/jpeg",
        mediaType = MediaType.PHOTO.name,
        sizeBytes = 1_992_294L,
        width = 2268,
        height = 4032,
        dateTaken = 1729244713000L, // 2024-10-18 09:45:13 UTC
        dateAdded = 1743272338000L, // 2025-03-29 18:18:58 UTC
        cameraMake = "Apple",
        cameraModel = "iPhone 11",
        lensModel = "iPhone 11 back dual wide camera 4.25mm f/1.8",
        apertureRaw = "54823/32325",
        shutterRaw = "1.7400382808421786E-4",
        iso = "32",
        focalLengthRaw = "17/4",
        flashRaw = 16,
        latitude = 10.4806,
        longitude = -66.9036
    )

    @Test
    fun `formats Spanish HTML photo metadata cleanly and hides GPS by default`() {
        val caption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = samplePhoto,
            includeGps = false,
            zoneId = ZoneOffset.UTC
        )

        assertTrue(caption.contains("<b>Metadatos de la foto</b>"))
        assertTrue(caption.contains("<code>20241222_123852.jpg</code>"))
        assertTrue(caption.contains("2268 × 4032 px"))
        assertTrue(caption.contains("<b>Cámara</b>"))
        assertTrue(caption.contains("Apple"))
        assertTrue(caption.contains("iPhone 11"))
        assertTrue(caption.contains("Apertura: f/1.7"))
        assertTrue(caption.contains("Obturación: 1/5747 s"))
        assertTrue(caption.contains("Distancia focal: 4.25 mm"))
        assertTrue(caption.contains("Flash: Desactivado"))
        assertTrue(caption.contains("#apple"))
        assertTrue(caption.contains("#iphone_11"))
        assertTrue(caption.contains("#2024_10"))
        assertFalse("GPS must be omitted by default", caption.contains("10.4806"))
        assertTrue(caption.length <= TelegramCaptionFormatter.MAX_CAPTION_LENGTH)
    }

    @Test
    fun `includes GPS only when explicitly opted in`() {
        val caption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = samplePhoto,
            includeGps = true,
            zoneId = ZoneOffset.UTC
        )
        assertTrue(caption.contains("<b>Ubicación</b>"))
        assertTrue(caption.contains("10.48060, -66.90360"))
    }

    @Test
    fun `formats chunked video metadata with Part 1 banner and video technical details`() {
        val video = RichMediaMetadata(
            fileName = "concierto <live>.mp4",
            mimeType = "video/mp4",
            mediaType = MediaType.VIDEO.name,
            sizeBytes = 75L * 1024L * 1024L,
            width = 1920,
            height = 1080,
            durationMs = 95_000L,
            dateTaken = 1729244713000L,
            dateAdded = 1743272338000L,
            frameRate = 60.0,
            bitrateBps = 12_500_000L,
            videoCodec = "MP4"
        )

        val caption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = video,
            chunkInfo = 1 to 4,
            extraUserTags = listOf("musica"),
            zoneId = ZoneOffset.UTC
        )

        assertTrue(caption.contains("Parte 1/4 · Reensamblado automático en Cista."))
        assertTrue(caption.contains("<b>Metadatos del video</b>"))
        assertTrue(caption.contains("concierto &lt;live&gt;.mp4"))
        assertTrue(caption.contains("Duración: 1:35"))
        assertTrue(caption.contains("60.0 fps"))
        assertTrue(caption.contains("#video"))
        assertTrue(caption.contains("#musica"))
    }
}
