package com.cista.app.e2e.tier4

import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.SyncState
import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.AlbumStripSlot
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.VisualSearchEngine
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.ThemeReflector
import com.cista.app.e2e.support.ThemeReflector.argbLong
import com.cista.app.ui.theme.WcagContrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Tier 4 — End-to-End Application Journey #5:
 * Multi-timezone travel curator workflow spanning Tokyo (UTC+9), Madrid (UTC+1/+2), and Caracas
 * (UTC-4), upgrading from v1.1.0 TERRACOTTA theme, validating NOSTALGIA_DSI & OLED_NIGHT WCAG
 * compliance, applying exclusive DSi marks, verifying timezone-aware Modo Mesa milestones, and
 * planning a STAR-only virtual album backup.
 */
class T4_05_MultiTimezoneDsiCuratorWorkflowE2eTest {

    @Test
    fun multiTimezoneTravelCuratorWorkflowEndToEnd() {
        // 1. Migrate legacy v1.1.0 TERRACOTTA preference and switch to Nostalgia DSi + Mesa default
        assertEquals(CistaThemePreset.EDITORIAL_CLAY, CistaThemePreset.fromStoredName("TERRACOTTA"))
        val cfg = CistaConfig(
            themePreset = CistaThemePreset.NOSTALGIA_DSI,
            albumDefaultViewMode = AlbumViewMode.MESA
        )
        assertEquals("Nostalgia DSi", cfg.themePreset.displayName)
        assertEquals(AlbumViewMode.MESA, cfg.albumDefaultViewMode)

        // Verify WCAG compliance on OLED & extended Date Milestone AAA tokens
        val oled = ThemeReflector.findOledDarkScheme()
        assertNotNull(oled)
        assertEquals(0xFF000000L, oled!!.scheme.background.argbLong())
        assertTrue(WcagContrast.contrastRatio(oled.scheme.outline.argbLong(), oled.scheme.surface.argbLong()) >= 3.0)
        val extended = ThemeReflector.discoverExtendedColors()
        assertTrue(extended.isNotEmpty())
        for (snap in extended) {
            val fg = snap.colorTokens.entries.first { it.key.equals("dateMilestoneFg", ignoreCase = true) }.value
            val bg = snap.colorTokens.entries.first { it.key.equals("dateMilestoneBg", ignoreCase = true) }.value
            assertTrue(WcagContrast.contrastRatio(fg, bg) >= 7.0)
        }

        // 2. Travel photos captured across midnight UTC boundaries (Tokyo, Madrid, Caracas)
        val tokyo = ZoneId.of("Asia/Tokyo")
        val madrid = ZoneId.of("Europe/Madrid")
        val caracas = ZoneId.of("America/Caracas")

        val rawTrip = listOf(
            E2eFixtures.mediaItem("jp-1", dateTaken = E2eFixtures.epochMillis(2025, 8, 25, 16, 0, zoneId = ZoneOffset.UTC), dsiMark = DsiMark.NONE, isFavorite = true), // Aug 26 in Tokyo
            E2eFixtures.mediaItem("jp-2", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 15, 30, zoneId = ZoneOffset.UTC), dsiMark = DsiMark.CLOVER),                // Aug 27 in Tokyo
            E2eFixtures.mediaItem("es-1", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 22, 30, zoneId = ZoneOffset.UTC), dsiMark = DsiMark.STAR),                  // Aug 27 in Madrid, Aug 26 in Caracas
            E2eFixtures.mediaItem("ve-1", dateTaken = E2eFixtures.epochMillis(2025, 8, 27, 2, 0, zoneId = ZoneOffset.UTC), dsiMark = DsiMark.STAR),                    // Aug 26 in Caracas
            E2eFixtures.mediaItem("ve-2", dateTaken = E2eFixtures.epochMillis(2025, 8, 27, 6, 0, zoneId = ZoneOffset.UTC), dsiMark = DsiMark.HEART)                    // Aug 27 in Caracas
        )

        // 3. Verify exclusive DSi marks (legacy favorite jp-1 resolves to HEART; explicit marks override)
        assertEquals(DsiMark.HEART, rawTrip[0].effectiveMark)
        assertEquals(DsiMark.CLOVER, rawTrip[1].effectiveMark)
        assertEquals(DsiMark.STAR, rawTrip[2].effectiveMark)

        // Curator promotes jp-2 from CLOVER -> STAR (exclusive replacement)
        val curatedTrip = rawTrip.map { item ->
            if (item.id == "jp-2") item.copy(dsiMark = DsiMark.STAR, isFavorite = false) else item
        }

        // 4. Verify Modo Mesa Date Milestones adapt cleanly across all three timezones with unique slotKeys
        val tokyoSlots = AlbumStripBuilder.build(curatedTrip, tokyo)
        val madridSlots = AlbumStripBuilder.build(curatedTrip, madrid)
        val caracasSlots = AlbumStripBuilder.build(curatedTrip, caracas)

        for ((zoneName, slots) in listOf("Tokyo" to tokyoSlots, "Madrid" to madridSlots, "Caracas" to caracasSlots)) {
            assertEquals("$zoneName slotKeys must be unique", slots.size, slots.map { it.slotKey }.toSet().size)
            val milestones = slots.filterIsInstance<AlbumStripSlot.DateMilestone>()
            assertEquals("$zoneName milestone counts must sum to 5", 5, milestones.sumOf { it.itemCountOnDay })
            for (i in curatedTrip.indices) {
                val pos = AlbumStripBuilder.slotIndexForMediaIndex(slots, i)
                assertTrue("$zoneName media index $i must map to valid slot", pos >= 1)
                assertEquals(curatedTrip[i].id, (slots[pos] as AlbumStripSlot.MediaSlot).mediaId)
            }
        }
        // Caracas groups Aug 25 (jp-1), Aug 26 (jp-2, es-1, ve-1), Aug 27 (ve-2) -> 3 milestones
        assertEquals(3, caracasSlots.filterIsInstance<AlbumStripSlot.DateMilestone>().size)

        // 5. Filter STAR items via VisualSearchEngine and plan STAR-only upload batch
        val starItems = VisualSearchEngine.filter(
            items = curatedTrip,
            filters = AdvancedSearchFilters(dsiMark = DsiMark.STAR),
            nowMillis = E2eFixtures.epochMillis(2025, 8, 28),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(setOf("jp-2", "es-1", "ve-1"), starItems.map { it.id }.toSet())

        val starBatches = BatchPlanner.planAllBatches(
            allMedia = curatedTrip,
            criteria = BatchSelectionCriteria(
                direction = BatchDirection.UPLOAD,
                explicitIds = starItems.map { it.id }.toSet()
            )
        )
        assertEquals(1, starBatches.size)
        assertEquals(setOf("jp-2", "es-1", "ve-1"), starBatches[0].selectedItems.map { it.id }.toSet())
        assertTrue(starBatches[0].selectedItems.all { it.syncState == SyncState.LOCAL_ONLY && it.effectiveMark == DsiMark.STAR })
    }
}
