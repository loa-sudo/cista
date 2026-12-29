package com.cista.app

import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.ColorClassifier
import com.cista.app.domain.search.DateFilterPreset
import com.cista.app.domain.search.SizeFilterPreset
import com.cista.app.domain.search.SpanishLabelTranslator
import com.cista.app.domain.search.VisualSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class VisualSearchEngineTest {

    @Test
    fun `classifies pure RGB colors into expected dominant color buckets`() {
        assertEquals(DominantColorBucket.RED, ColorClassifier.classifyRgb(0xFFE53935.toInt()))
        assertEquals(DominantColorBucket.GREEN, ColorClassifier.classifyRgb(0xFF43A047.toInt()))
        assertEquals(DominantColorBucket.BLUE, ColorClassifier.classifyRgb(0xFF1E88E5.toInt()))
        assertEquals(DominantColorBucket.WHITE, ColorClassifier.classifyRgb(0xFFFAFAFA.toInt()))
        assertEquals(DominantColorBucket.BLACK, ColorClassifier.classifyRgb(0xFF121212.toInt()))
        assertEquals(DominantColorBucket.GRAY, ColorClassifier.classifyRgb(0xFF888888.toInt()))
    }

    @Test
    fun `translates ML Kit labels to Spanish while keeping original English term`() {
        val dog = SpanishLabelTranslator.expandToSpanishAndOriginal("Dog")
        assertTrue(dog.contains("perro"))
        assertTrue(dog.contains("mascota"))
        assertTrue(dog.contains("dog"))

        val beach = SpanishLabelTranslator.expandToSpanishAndOriginal("Beach")
        assertTrue(beach.contains("playa"))
        assertTrue(beach.contains("mar"))
    }

    @Test
    fun `filters by DSi mark, format normalization, dominant color, size, and Spanish AI label`() {
        val now = 1766960000000L
        val items = listOf(
            MediaItemEntity(
                id = "1",
                localUri = "content://1",
                fileName = "playa_perro.jpeg",
                mimeType = "image/jpeg",
                mediaType = MediaType.PHOTO,
                sizeBytes = 3L * 1024L * 1024L,
                dateTaken = now - 2L * 86_400_000L,
                dateAdded = now,
                bucketName = "WhatsApp Images",
                dsiMark = DsiMark.CLOVER,
                dominantColor = DominantColorBucket.BLUE.name,
                aiLabelsCsv = "playa,mar,perro,dog"
            ),
            MediaItemEntity(
                id = "2",
                localUri = "content://2",
                fileName = "clip_grande.mp4",
                mimeType = "video/mp4",
                mediaType = MediaType.VIDEO,
                sizeBytes = 150L * 1024L * 1024L,
                dateTaken = now - 60L * 86_400_000L,
                dateAdded = now,
                bucketName = "Camera",
                dsiMark = DsiMark.STAR,
                dominantColor = DominantColorBucket.BLACK.name,
                aiLabelsCsv = "noche,concierto"
            )
        )

        val matchedPhoto = VisualSearchEngine.filter(
            items = items,
            filters = AdvancedSearchFilters(
                query = "playa perro",
                dsiMark = DsiMark.CLOVER,
                formats = setOf("JPG"), // should match .jpeg via normalization
                colorBucket = DominantColorBucket.BLUE,
                sizePreset = SizeFilterPreset.MEDIUM,
                datePreset = DateFilterPreset.LAST_7_DAYS
            ),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("1"), matchedPhoto.map { it.id })

        val matchedVideo = VisualSearchEngine.filter(
            items = items,
            filters = AdvancedSearchFilters(
                dsiMark = DsiMark.STAR,
                sizePreset = SizeFilterPreset.HUGE,
                formats = setOf("MP4")
            ),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("2"), matchedVideo.map { it.id })
    }
}
