package com.cista.app.e2e.tier2

import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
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
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Tier 2 — F-E2E-8: Visual Search, DSi Markers & Auto-Backup Schedule Boundary & Negative Cases.
 */
class T2_08_SearchDsiAndScheduleBoundaryTest {

    @Test
    fun effectiveMarkUpgradesLegacyFavoriteToHeartWhileExplicitCloverOrStarOverrides() {
        val now = E2eFixtures.epochMillis(2025, 8, 26, 12, 0)
        val legacyFav = E2eFixtures.mediaItem("legacy-fav", dsiMark = DsiMark.NONE, isFavorite = true)
        val cloverWithLegacyFav = E2eFixtures.mediaItem("clover-override", dsiMark = DsiMark.CLOVER, isFavorite = true)
        val starOnly = E2eFixtures.mediaItem("star-only", dsiMark = DsiMark.STAR, isFavorite = false)

        assertEquals(DsiMark.HEART, legacyFav.effectiveMark)
        assertEquals(DsiMark.CLOVER, cloverWithLegacyFav.effectiveMark)
        assertEquals(DsiMark.STAR, starOnly.effectiveMark)

        val all = listOf(legacyFav, cloverWithLegacyFav, starOnly)
        assertEquals(
            listOf("legacy-fav"),
            VisualSearchEngine.filter(all, AdvancedSearchFilters(dsiMark = DsiMark.HEART), nowMillis = now, zoneId = ZoneOffset.UTC).map { it.id }
        )
        assertEquals(
            listOf("clover-override"),
            VisualSearchEngine.filter(all, AdvancedSearchFilters(dsiMark = DsiMark.CLOVER), nowMillis = now, zoneId = ZoneOffset.UTC).map { it.id }
        )
    }

    @Test
    fun contradictoryAndEmptyAlbumScopeFiltersReturnEmptySafely() {
        val now = E2eFixtures.epochMillis(2025, 8, 26, 12, 0)
        val items = listOf(
            E2eFixtures.mediaItem("l1", syncState = SyncState.LOCAL_ONLY),
            E2eFixtures.mediaItem("c1", localUri = null, syncState = SyncState.CLOUD_ONLY, telegramMessageId = 1L, telegramFileId = "f1")
        )

        val contradictory = VisualSearchEngine.filter(
            items = items,
            filters = AdvancedSearchFilters(onlyLocal = true, onlyCloudOnly = true),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertTrue("onlyLocal && onlyCloudOnly must cleanly return empty", contradictory.isEmpty())

        val emptyVirtualAlbum = VisualSearchEngine.filter(
            items = items,
            filters = AdvancedSearchFilters(),
            allowedVirtualAlbumMediaIds = emptySet(),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertTrue("Empty allowedVirtualAlbumMediaIds set must match 0 items", emptyVirtualAlbum.isEmpty())

        val unrestrictedAlbum = VisualSearchEngine.filter(
            items = items,
            filters = AdvancedSearchFilters(),
            allowedVirtualAlbumMediaIds = null,
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(2, unrestrictedAlbum.size)
    }

    @Test
    fun sizePresetExactBoundariesMatchTwoTwentyAndHundredMiBThresholds() {
        val now = E2eFixtures.epochMillis(2025, 8, 26, 12, 0)
        val mb = 1024L * 1024L
        val items = listOf(
            E2eFixtures.mediaItem("under-2", sizeBytes = 2 * mb - 1L),
            E2eFixtures.mediaItem("exact-2", sizeBytes = 2 * mb),
            E2eFixtures.mediaItem("exact-20", sizeBytes = 20 * mb),
            E2eFixtures.mediaItem("over-20", sizeBytes = 20 * mb + 1L),
            E2eFixtures.mediaItem("exact-100", sizeBytes = 100 * mb),
            E2eFixtures.mediaItem("over-100", sizeBytes = 100 * mb + 1L)
        )

        fun idsFor(preset: SizeFilterPreset) = VisualSearchEngine.filter(
            items,
            AdvancedSearchFilters(sizePreset = preset),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        ).map { it.id }.toSet()

        assertEquals(setOf("under-2"), idsFor(SizeFilterPreset.SMALL))
        assertEquals(setOf("exact-2", "exact-20"), idsFor(SizeFilterPreset.MEDIUM))
        assertEquals(setOf("over-20", "exact-100", "over-100"), idsFor(SizeFilterPreset.LARGE))
        assertEquals(setOf("over-100"), idsFor(SizeFilterPreset.HUGE))
    }

    @Test
    fun datePresetsHandleTodayThisYearAndCustomInvertedOrHalfOpenBounds() {
        val now = E2eFixtures.epochMillis(2025, 8, 26, 15, 0, zoneId = ZoneOffset.UTC)
        val items = listOf(
            E2eFixtures.mediaItem("prev-year", dateTaken = E2eFixtures.epochMillis(2024, 12, 31, 23, 59, 59)),
            E2eFixtures.mediaItem("jan-1", dateTaken = E2eFixtures.epochMillis(2025, 1, 1, 0, 0, 0)),
            E2eFixtures.mediaItem("yesterday-late", dateTaken = E2eFixtures.epochMillis(2025, 8, 25, 23, 59, 59)),
            E2eFixtures.mediaItem("today-start", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 0, 0, 0))
        )

        val today = VisualSearchEngine.filter(
            items,
            AdvancedSearchFilters(datePreset = DateFilterPreset.TODAY),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf("today-start"), today.map { it.id })

        val thisYear = VisualSearchEngine.filter(
            items,
            AdvancedSearchFilters(datePreset = DateFilterPreset.THIS_YEAR),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(setOf("jan-1", "yesterday-late", "today-start"), thisYear.map { it.id }.toSet())

        // Inverted custom range -> empty
        val inverted = VisualSearchEngine.filter(
            items,
            AdvancedSearchFilters(
                datePreset = DateFilterPreset.CUSTOM,
                customFromMillis = E2eFixtures.epochMillis(2025, 9, 1),
                customToMillis = E2eFixtures.epochMillis(2025, 8, 1)
            ),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertTrue(inverted.isEmpty())

        // Half-open custom range (only customToMillis set)
        val upToJan1 = VisualSearchEngine.filter(
            items,
            AdvancedSearchFilters(
                datePreset = DateFilterPreset.CUSTOM,
                customFromMillis = null,
                customToMillis = E2eFixtures.epochMillis(2025, 1, 1, 0, 0, 0)
            ),
            nowMillis = now,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(setOf("prev-year", "jan-1"), upToJan1.map { it.id }.toSet())
    }

    @Test
    fun translatorAndColorClassifierHandleBlankUnknownAndWrapAroundHueBoundaries() {
        assertTrue(SpanishLabelTranslator.expandToSpanishAndOriginal("").isEmpty())
        assertTrue(SpanishLabelTranslator.expandToSpanishAndOriginal("   ").isEmpty())
        assertEquals(listOf("dragonfly_custom"), SpanishLabelTranslator.expandToSpanishAndOriginal("  Dragonfly_Custom "))

        // Wrap-around red near 350°..360° (magenta-red) and near 0°..10°
        assertEquals(DominantColorBucket.RED, ColorClassifier.classifyRgb(0xFF_F0_10_38.toInt()))
        assertEquals(DominantColorBucket.RED, ColorClassifier.classifyRgb(0xFF_F0_20_10.toInt()))
        assertEquals(DominantColorBucket.BLACK, ColorClassifier.classifyRgb(0xFF_00_00_00.toInt()))
        assertEquals(DominantColorBucket.WHITE, ColorClassifier.classifyRgb(0xFF_FF_FF_FF.toInt()))
        assertEquals(DominantColorBucket.GRAY, ColorClassifier.classifyRgb(0xFF_70_70_70.toInt()))
    }

    @Test
    fun backupScheduleWindowHandles24hEqualBoundsNegativeOverflowMinutesAndDisabledConfig() {
        // Equal start == end -> 24h active
        assertTrue(BackupScheduleWindow.isWithinWindow(0, 0, 0))
        assertTrue(BackupScheduleWindow.isWithinWindow(720, 720, 720))
        assertTrue(BackupScheduleWindow.isWithinWindow(1439, 0, 1440))

        // Negative & overflow minute wrapping
        assertEquals("23:00", BackupScheduleWindow.formatMinutes(-60))
        assertEquals("23:59", BackupScheduleWindow.formatMinutes(-1))
        assertEquals("00:00", BackupScheduleWindow.formatMinutes(1440))
        assertEquals("01:00", BackupScheduleWindow.formatMinutes(1500))
        assertTrue(BackupScheduleWindow.isWithinWindow(-1, 23 * 60, 6 * 60))   // 23:59 inside overnight
        assertTrue(BackupScheduleWindow.isWithinWindow(1500, 23 * 60, 6 * 60)) // 01:00 inside overnight

        // Disabled schedule in CistaConfig always permits backup regardless of clock time
        val disabledCfg = CistaConfig(
            autoBackupScheduleEnabled = false,
            autoBackupStartMinutes = 23 * 60,
            autoBackupEndMinutes = 6 * 60
        )
        assertTrue(BackupScheduleWindow.isNowWithinConfigSchedule(disabledCfg, LocalTime.of(14, 0)))

        val enabledCfg = disabledCfg.copy(autoBackupScheduleEnabled = true)
        assertFalse(BackupScheduleWindow.isNowWithinConfigSchedule(enabledCfg, LocalTime.of(14, 0)))
        assertTrue(BackupScheduleWindow.isNowWithinConfigSchedule(enabledCfg, LocalTime.of(2, 30)))
    }
}
