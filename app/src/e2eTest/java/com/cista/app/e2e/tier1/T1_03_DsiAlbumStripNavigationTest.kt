package com.cista.app.e2e.tier1

import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.CistaConfig
import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.AlbumStripSlot
import com.cista.app.e2e.support.E2eFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * Tier 1 — F-E2E-3: Nintendo DSi-Inspired Album Strip & Navigation Feature Coverage.
 */
class T1_03_DsiAlbumStripNavigationTest {

    @Test
    fun albumViewModeEnumProvidesMesaDefaultAndGridToggle() {
        val modes = AlbumViewMode.entries
        assertEquals(2, modes.size)
        assertEquals("Mesa", AlbumViewMode.MESA.label)
        assertEquals("Cuadrícula", AlbumViewMode.GRID.label)
        assertEquals(AlbumViewMode.MESA, CistaConfig().albumDefaultViewMode)
    }

    @Test
    fun singleDayAlbumEmitsOneDateMilestoneFollowedByOrderedMediaSlots() {
        val items = (0 until 5).map { idx ->
            E2eFixtures.mediaItem(
                id = "day1-$idx",
                dateTaken = E2eFixtures.epochMillis(2025, 8, 26, hour = 8 + idx, minute = 15, zoneId = ZoneOffset.UTC)
            )
        }

        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)
        assertEquals("1 milestone + 5 media slots", 6, slots.size)

        val milestone = slots[0] as AlbumStripSlot.DateMilestone
        assertEquals(0, milestone.firstMediaIndex)
        assertEquals(5, milestone.itemCountOnDay)
        assertEquals("2025", milestone.yearLabel)
        val normalizedLabel = E2eFixtures.normalizeSpanishDayMonth(milestone.dayMonthLabel)
        assertTrue(
            "Expected day/month label to represent 26 AGO, got '${milestone.dayMonthLabel}'",
            normalizedLabel.contains("26") && normalizedLabel.contains("AGO")
        )

        for (i in items.indices) {
            val mediaSlot = slots[i + 1] as AlbumStripSlot.MediaSlot
            assertEquals(items[i].id, mediaSlot.mediaId)
            assertEquals(i, mediaSlot.mediaIndex)
        }
    }

    @Test
    fun multiDayAndMultiYearAlbumEmitsAccurateSpanishDateMilestonesAndFirstMediaIndices() {
        val items = listOf(
            E2eFixtures.mediaItem("m0", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 10, 0, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("m1", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 17, 30, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("m2", dateTaken = E2eFixtures.epochMillis(2025, 12, 31, 22, 0, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("m3", dateTaken = E2eFixtures.epochMillis(2026, 1, 1, 9, 0, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("m4", dateTaken = E2eFixtures.epochMillis(2026, 1, 1, 14, 0, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("m5", dateTaken = E2eFixtures.epochMillis(2026, 1, 1, 20, 0, zoneId = ZoneOffset.UTC))
        )

        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)
        val milestones = slots.filterIsInstance<AlbumStripSlot.DateMilestone>()
        assertEquals(3, milestones.size)

        assertEquals(0, milestones[0].firstMediaIndex)
        assertEquals(2, milestones[0].itemCountOnDay)
        assertEquals("2025", milestones[0].yearLabel)
        assertTrue(E2eFixtures.normalizeSpanishDayMonth(milestones[0].dayMonthLabel).contains("26"))

        assertEquals(2, milestones[1].firstMediaIndex)
        assertEquals(1, milestones[1].itemCountOnDay)
        assertEquals("2025", milestones[1].yearLabel)
        assertTrue(E2eFixtures.normalizeSpanishDayMonth(milestones[1].dayMonthLabel).contains("31"))

        assertEquals(3, milestones[2].firstMediaIndex)
        assertEquals(3, milestones[2].itemCountOnDay)
        assertEquals("2026", milestones[2].yearLabel)
        assertTrue(E2eFixtures.normalizeSpanishDayMonth(milestones[2].dayMonthLabel).contains("ENE"))
    }

    @Test
    fun slotIndexForMediaIndexMapsEveryMediaItemToItsExactStripPosition() {
        val items = listOf(
            E2eFixtures.mediaItem("a0", dateTaken = E2eFixtures.epochMillis(2025, 7, 10, 9, 0)),
            E2eFixtures.mediaItem("a1", dateTaken = E2eFixtures.epochMillis(2025, 7, 10, 11, 0)),
            E2eFixtures.mediaItem("a2", dateTaken = E2eFixtures.epochMillis(2025, 7, 11, 9, 0)),
            E2eFixtures.mediaItem("a3", dateTaken = E2eFixtures.epochMillis(2025, 7, 12, 9, 0))
        )

        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)
        // Expected layout: [M(Jul10), a0, a1, M(Jul11), a2, M(Jul12), a3]
        assertEquals(1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 0))
        assertEquals(2, AlbumStripBuilder.slotIndexForMediaIndex(slots, 1))
        assertEquals(4, AlbumStripBuilder.slotIndexForMediaIndex(slots, 2))
        assertEquals(6, AlbumStripBuilder.slotIndexForMediaIndex(slots, 3))

        for (i in items.indices) {
            val slotPos = AlbumStripBuilder.slotIndexForMediaIndex(slots, i)
            val resolved = slots[slotPos] as AlbumStripSlot.MediaSlot
            assertEquals(items[i].id, resolved.mediaId)
            assertEquals(i, resolved.mediaIndex)
        }
    }

    @Test
    fun nextAndPrevMediaIndexStepDeterministicallyAcrossAlbum() {
        val total = 5
        var cursor = 0
        val forwardWalk = mutableListOf(cursor)
        repeat(total - 1) {
            cursor = AlbumStripBuilder.nextMediaIndex(cursor, total)
            forwardWalk.add(cursor)
        }
        assertEquals(listOf(0, 1, 2, 3, 4), forwardWalk)

        val backwardWalk = mutableListOf(cursor)
        repeat(total - 1) {
            cursor = AlbumStripBuilder.prevMediaIndex(cursor, total)
            backwardWalk.add(cursor)
        }
        assertEquals(listOf(4, 3, 2, 1, 0), backwardWalk)
    }

    @Test
    fun allGeneratedStripSlotsHaveUniqueKeysAndValidStructuralInvariants() {
        val items = (0 until 30).map { idx ->
            E2eFixtures.mediaItem(
                id = "photo-$idx",
                dateTaken = E2eFixtures.epochMillis(2025, 8, 1 + (idx / 5), hour = 9 + (idx % 5))
            )
        }

        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)
        val keys = slots.map { it.slotKey }
        assertEquals("Every slotKey must be globally unique for LazyRow", slots.size, keys.toSet().size)
        assertTrue("All slotKeys must be non-blank", keys.all { it.isNotBlank() })

        val milestones = slots.filterIsInstance<AlbumStripSlot.DateMilestone>()
        val mediaSlots = slots.filterIsInstance<AlbumStripSlot.MediaSlot>()
        assertEquals(items.size, mediaSlots.size)
        assertEquals(items.size, milestones.sumOf { it.itemCountOnDay })
        assertEquals((0 until items.size).toList(), mediaSlots.map { it.mediaIndex })

        for (i in slots.indices) {
            val slot = slots[i]
            if (slot is AlbumStripSlot.DateMilestone) {
                assertTrue("DateMilestone at $i must be followed by a MediaSlot", i + 1 < slots.size)
                val next = slots[i + 1]
                assertTrue("Zero consecutive DateMilestones allowed", next is AlbumStripSlot.MediaSlot)
                assertEquals(slot.firstMediaIndex, (next as AlbumStripSlot.MediaSlot).mediaIndex)
            }
        }
    }
}
