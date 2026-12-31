package com.cista.app.e2e.tier1

import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.domain.batch.BackupScheduleWindow
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.ColorClassifier
import com.cista.app.domain.search.DateFilterPreset
import com.cista.app.domain.search.SizeFilterPreset
import com.cista.app.domain.search.SpanishLabelTranslator
import com.cista.app.domain.search.VisualSearchEngine
import com.cista.app.e2e.support.E2eFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * Tier 1 — F-E2E-8: Visual Search, DSi Markers & Auto-Backup Schedule Feature Coverage.
 */
class T1_08_VisualSearchDsiAndScheduleTest {

    @Test
    fun visualSearchEngineFiltersCloudOnlyItemsWithoutLocalCopy() {
        val now = E2eFixtures.epochMillis(2025, 8, 26, 18, 0)
        val items = listOf(
            E2eFixtures.mediaItem(
                id = "cloud-only-1",
                localUri = null,
                syncState = SyncState.CLOUD_ONLY,
                telegramMessageId = 101L,
                telegramFileId = "f101",
                telegramThumbFileId = "t101",
                aiLabelsCsv = "playa,mar"
            ),
            E2eFixtures.mediaItem(
                id = "backed-up-1",
                syncState = SyncState.BACKED_UP,
                telegramMessageId = 102L,
                telegramFileId = "f102"
            ),
            E2eFixtures.mediaItem(id = "local-only-1", syncState = SyncState.LOCAL_ONLY),
            E2eFixtures.mediaItem(id = "failed-1", syncState = SyncState.FAILED)
        )

        val cloudOnly = VisualSearchEngine.filter(
            items = items,
            filters = AdvancedSearchFilters(onlyCloudOnly = true),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("cloud-only-1"), cloudOnly.map { it.id })

        val inCloud = VisualSearchEngine.filter(
            items = items,
            filters = AdvancedSearchFilters(onlyInCloud = true),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(setOf("cloud-only-1", "backed-up-1"), inCloud.map { it.id }.toSet())

        val onlyLocal = VisualSearchEngine.filter(
            items = items,
            filters = AdvancedSearchFilters(onlyLocal = true),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(setOf("local-only-1", "failed-1"), onlyLocal.map { it.id }.toSet())
    }

    @Test
    fun visualSearchEngineFiltersExclusiveDsiMarksAcrossHeartCloverAndStar() {
        val now = E2eFixtures.epochMillis(2025, 8, 26, 18, 0)
        val items = listOf(
            E2eFixtures.mediaItem("heart-item", dsiMark = DsiMark.HEART, isFavorite = true),
            E2eFixtures.mediaItem("clover-item", dsiMark = DsiMark.CLOVER),
            E2eFixtures.mediaItem("star-item", dsiMark = DsiMark.STAR),
            E2eFixtures.mediaItem("none-item", dsiMark = DsiMark.NONE)
        )

        assertEquals(
            listOf("heart-item"),
            VisualSearchEngine.filter(items, AdvancedSearchFilters(dsiMark = DsiMark.HEART), nowMillis = now, zoneId = ZoneOffset.UTC).map { it.id }
        )
        assertEquals(
            listOf("clover-item"),
            VisualSearchEngine.filter(items, AdvancedSearchFilters(dsiMark = DsiMark.CLOVER), nowMillis = now, zoneId = ZoneOffset.UTC).map { it.id }
        )
        assertEquals(
            listOf("star-item"),
            VisualSearchEngine.filter(items, AdvancedSearchFilters(dsiMark = DsiMark.STAR), nowMillis = now, zoneId = ZoneOffset.UTC).map { it.id }
        )
        // Spanish text search for DSi marker label also works
        assertEquals(
            listOf("clover-item"),
            VisualSearchEngine.filter(items, AdvancedSearchFilters(query = "trébol"), nowMillis = now, zoneId = ZoneOffset.UTC).map { it.id }
        )
    }

    @Test
    fun visualSearchEngineCombinesTextFormatColorSizeAndDateFilters() {
        val now = E2eFixtures.epochMillis(2025, 8, 26, 20, 0)
        val target = E2eFixtures.mediaItem(
            id = "match",
            fileName = "sunset_beach.jpeg",
            mimeType = "image/jpeg",
            mediaType = MediaType.PHOTO,
            sizeBytes = 5L * 1024L * 1024L,
            dateTaken = E2eFixtures.epochMillis(2025, 8, 25, 16, 0),
            bucketName = "Vacaciones",
            dominantColor = DominantColorBucket.ORANGE.name,
            aiLabelsCsv = "atardecer,playa,sunset",
            metadataJson = """{"cameraMake":"Fujifilm","cameraModel":"X-T5"}"""
        )
        val wrongColor = target.copy(id = "wrong-color", dominantColor = DominantColorBucket.BLUE.name)
        val wrongDate = target.copy(id = "wrong-date", dateTaken = E2eFixtures.epochMillis(2025, 6, 1, 12, 0))
        val wrongFormat = target.copy(id = "wrong-format", fileName = "sunset_beach.png", mimeType = "image/png")

        val filters = AdvancedSearchFilters(
            query = "playa atardecer",
            mediaType = MediaType.PHOTO,
            datePreset = DateFilterPreset.LAST_7_DAYS,
            sizePreset = SizeFilterPreset.MEDIUM,
            formats = setOf("JPG"), // normalizes .jpeg -> JPG
            colorBucket = DominantColorBucket.ORANGE,
            bucketName = "Vacaciones",
            cameraQuery = "fujifilm"
        )
        assertEquals("JPG", VisualSearchEngine.normalizeFormat(" jpeg "))
        assertEquals(7, filters.activeFilterCount)

        val result = VisualSearchEngine.filter(
            items = listOf(target, wrongColor, wrongDate, wrongFormat),
            filters = filters,
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("match"), result.map { it.id })
    }

    @Test
    fun spanishLabelTranslatorExpandsEnglishMlKitLabelsToSpanishAndOriginal() {
        val dog = SpanishLabelTranslator.expandToSpanishAndOriginal("Dog")
        assertTrue(dog.contains("perro"))
        assertTrue(dog.contains("mascota"))
        assertTrue(dog.contains("dog"))

        val beach = SpanishLabelTranslator.expandToSpanishAndOriginal("  BEACH  ")
        assertTrue(beach.contains("playa"))
        assertTrue(beach.contains("mar"))
        assertTrue(beach.contains("beach"))

        val sunset = SpanishLabelTranslator.expandToSpanishAndOriginal("sunset")
        assertTrue(sunset.contains("atardecer"))
        assertTrue(sunset.contains("sunset"))
    }

    @Test
    fun colorClassifierMapsAllTenDominantColorBucketsAccurately() {
        assertEquals(DominantColorBucket.RED, ColorClassifier.classifyRgb(0xFF_E0_18_18.toInt()))
        assertEquals(DominantColorBucket.ORANGE, ColorClassifier.classifyRgb(0xFF_E8_7A_1A.toInt()))
        assertEquals(DominantColorBucket.YELLOW, ColorClassifier.classifyRgb(0xFF_E8_D8_20.toInt()))
        assertEquals(DominantColorBucket.GREEN, ColorClassifier.classifyRgb(0xFF_22_A8_4A.toInt()))
        assertEquals(DominantColorBucket.BLUE, ColorClassifier.classifyRgb(0xFF_20_64_D8.toInt()))
        assertEquals(DominantColorBucket.PURPLE, ColorClassifier.classifyRgb(0xFF_80_28_D0.toInt()))
        assertEquals(DominantColorBucket.PINK, ColorClassifier.classifyRgb(0xFF_E0_30_98.toInt()))
        assertEquals(DominantColorBucket.WHITE, ColorClassifier.classifyRgb(0xFF_F4_F4_F2.toInt()))
        assertEquals(DominantColorBucket.BLACK, ColorClassifier.classifyRgb(0xFF_12_12_12.toInt()))
        assertEquals(DominantColorBucket.GRAY, ColorClassifier.classifyRgb(0xFF_80_80_80.toInt()))
    }

    @Test
    fun backupScheduleWindowEvaluatesDaytimeAndOvernightWindowsAndFormatsTime() {
        // Daytime window 09:00..17:00
        assertFalse(BackupScheduleWindow.isWithinWindow(8 * 60 + 59, 9 * 60, 17 * 60))
        assertTrue(BackupScheduleWindow.isWithinWindow(9 * 60, 9 * 60, 17 * 60))
        assertTrue(BackupScheduleWindow.isWithinWindow(16 * 60 + 59, 9 * 60, 17 * 60))
        assertFalse(BackupScheduleWindow.isWithinWindow(17 * 60, 9 * 60, 17 * 60))

        // Overnight window 23:00..06:00
        assertFalse(BackupScheduleWindow.isWithinWindow(22 * 60 + 59, 23 * 60, 6 * 60))
        assertTrue(BackupScheduleWindow.isWithinWindow(23 * 60, 23 * 60, 6 * 60))
        assertTrue(BackupScheduleWindow.isWithinWindow(0, 23 * 60, 6 * 60))
        assertTrue(BackupScheduleWindow.isWithinWindow(5 * 60 + 59, 23 * 60, 6 * 60))
        assertFalse(BackupScheduleWindow.isWithinWindow(6 * 60, 23 * 60, 6 * 60))

        assertEquals("00:00", BackupScheduleWindow.formatMinutes(0))
        assertEquals("23:00", BackupScheduleWindow.formatMinutes(23 * 60))
        assertEquals("06:30", BackupScheduleWindow.formatMinutes(6 * 60 + 30))
    }
}
