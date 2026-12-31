package com.cista.app.e2e.tier2

import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.AlbumStripSlot
import com.cista.app.e2e.support.E2eFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Tier 2 — F-E2E-3: Nintendo DSi Album Strip Boundary, Timezone & Scale Robustness.
 */
class T2_03_DsiAlbumStripBoundaryTest {

    @Test
    fun emptyAlbumReturnsEmptySlotListAndSafeNavigationIndices() {
        val slots = AlbumStripBuilder.build(emptyList(), ZoneOffset.UTC)
        assertTrue(slots.isEmpty())
        assertEquals(-1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 0))
        assertEquals(-1, AlbumStripBuilder.slotIndexForMediaIndex(slots, -1))
        assertEquals(0, AlbumStripBuilder.nextMediaIndex(0, 0))
        assertEquals(0, AlbumStripBuilder.prevMediaIndex(0, 0))
    }

    @Test
    fun singleItemAlbumEmitsMilestoneAndSingleMediaSlotWithClampedStepNavigation() {
        val item = E2eFixtures.mediaItem(
            id = "solo-1",
            dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 12, 0, zoneId = ZoneOffset.UTC)
        )
        val slots = AlbumStripBuilder.build(listOf(item), ZoneOffset.UTC)
        assertEquals(2, slots.size)

        val milestone = slots[0] as AlbumStripSlot.DateMilestone
        assertEquals(0, milestone.firstMediaIndex)
        assertEquals(1, milestone.itemCountOnDay)
        assertEquals("2025", milestone.yearLabel)

        val mediaSlot = slots[1] as AlbumStripSlot.MediaSlot
        assertEquals("solo-1", mediaSlot.mediaId)
        assertEquals(0, mediaSlot.mediaIndex)
        assertEquals(1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 0))
        assertEquals(0, AlbumStripBuilder.nextMediaIndex(0, 1))
        assertEquals(0, AlbumStripBuilder.prevMediaIndex(0, 1))
    }

    @Test
    fun leapDayAndYearRolloverBoundariesEmitDistinctMilestones() {
        val items = listOf(
            E2eFixtures.mediaItem("d1", dateTaken = E2eFixtures.epochMillis(2024, 2, 28, 23, 59, 59)),
            E2eFixtures.mediaItem("d2", dateTaken = E2eFixtures.epochMillis(2024, 2, 29, 0, 0, 0)),
            E2eFixtures.mediaItem("d3", dateTaken = E2eFixtures.epochMillis(2024, 3, 1, 0, 0, 0)),
            E2eFixtures.mediaItem("d4", dateTaken = E2eFixtures.epochMillis(2025, 12, 31, 23, 59, 59)),
            E2eFixtures.mediaItem("d5", dateTaken = E2eFixtures.epochMillis(2026, 1, 1, 0, 0, 0))
        )

        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)
        val milestones = slots.filterIsInstance<AlbumStripSlot.DateMilestone>()
        assertEquals(5, milestones.size)
        assertEquals(listOf("2024", "2024", "2024", "2025", "2026"), milestones.map { it.yearLabel })
        assertEquals(listOf(0, 1, 2, 3, 4), milestones.map { it.firstMediaIndex })
        assertTrue(milestones.all { it.itemCountOnDay == 1 })
        assertTrue(E2eFixtures.normalizeSpanishDayMonth(milestones[1].dayMonthLabel).contains("29"))
    }

    @Test
    fun negativeAndPositiveUtcOffsetsSplitAndMergeDatesAccurately() {
        val caracas = ZoneId.of("America/Caracas") // UTC-4
        val tokyo = ZoneId.of("Asia/Tokyo")        // UTC+9

        // Case 1: Same UTC day (Aug 26 02:00Z & 06:00Z) splits into Aug 25 & Aug 26 in Caracas (UTC-4)
        val splitWestItems = listOf(
            E2eFixtures.mediaItem("w1", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 2, 0, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("w2", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 6, 0, zoneId = ZoneOffset.UTC))
        )
        assertEquals(1, AlbumStripBuilder.build(splitWestItems, ZoneOffset.UTC).filterIsInstance<AlbumStripSlot.DateMilestone>().size)
        val westMilestones = AlbumStripBuilder.build(splitWestItems, caracas).filterIsInstance<AlbumStripSlot.DateMilestone>()
        assertEquals(2, westMilestones.size)
        assertTrue(E2eFixtures.normalizeSpanishDayMonth(westMilestones[0].dayMonthLabel).contains("25"))
        assertTrue(E2eFixtures.normalizeSpanishDayMonth(westMilestones[1].dayMonthLabel).contains("26"))

        // Case 2: Same UTC day (Aug 26 14:00Z & 16:00Z) splits into Aug 26 & Aug 27 in Tokyo (UTC+9)
        val splitEastItems = listOf(
            E2eFixtures.mediaItem("e1", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 14, 0, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("e2", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 16, 0, zoneId = ZoneOffset.UTC))
        )
        assertEquals(1, AlbumStripBuilder.build(splitEastItems, ZoneOffset.UTC).filterIsInstance<AlbumStripSlot.DateMilestone>().size)
        val eastMilestones = AlbumStripBuilder.build(splitEastItems, tokyo).filterIsInstance<AlbumStripSlot.DateMilestone>()
        assertEquals(2, eastMilestones.size)
        assertTrue(E2eFixtures.normalizeSpanishDayMonth(eastMilestones[0].dayMonthLabel).contains("26"))
        assertTrue(E2eFixtures.normalizeSpanishDayMonth(eastMilestones[1].dayMonthLabel).contains("27"))

        // Case 3: Reverse merge (Aug 26 22:00Z & Aug 27 01:00Z -> 2 days in UTC, 1 day Aug 26 in UTC-4)
        val mergeItems = listOf(
            E2eFixtures.mediaItem("r1", dateTaken = E2eFixtures.epochMillis(2025, 8, 26, 22, 0, zoneId = ZoneOffset.UTC)),
            E2eFixtures.mediaItem("r2", dateTaken = E2eFixtures.epochMillis(2025, 8, 27, 1, 0, zoneId = ZoneOffset.UTC))
        )
        assertEquals(2, AlbumStripBuilder.build(mergeItems, ZoneOffset.UTC).filterIsInstance<AlbumStripSlot.DateMilestone>().size)
        val mergedMilestones = AlbumStripBuilder.build(mergeItems, caracas).filterIsInstance<AlbumStripSlot.DateMilestone>()
        assertEquals(1, mergedMilestones.size)
        assertEquals(2, mergedMilestones[0].itemCountOnDay)
    }

    @Test
    fun nonMonotonicInterleavedVirtualAlbumDatesPreserveGloballyUniqueSlotKeys() {
        val dayA = E2eFixtures.epochMillis(2025, 8, 10, 12, 0)
        val dayB = E2eFixtures.epochMillis(2025, 8, 11, 12, 0)
        val items = listOf(
            E2eFixtures.mediaItem("p0", dateTaken = dayA),
            E2eFixtures.mediaItem("p1", dateTaken = dayB),
            E2eFixtures.mediaItem("p2", dateTaken = dayA + 3_600_000L),
            E2eFixtures.mediaItem("p3", dateTaken = dayB + 3_600_000L)
        )

        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)
        val milestones = slots.filterIsInstance<AlbumStripSlot.DateMilestone>()
        assertEquals("Interleaved day switches must emit 4 milestones", 4, milestones.size)
        val uniqueKeys = slots.map { it.slotKey }.toSet()
        assertEquals(
            "All slotKeys must remain 100% unique even when calendar dates repeat in a virtual album",
            slots.size,
            uniqueKeys.size
        )
    }

    @Test
    fun large1200ItemAlbumBuildsFastWithCompleteStructuralInvariants() {
        val items = (0 until 1_200).map { i ->
            val day = i / 20 // 60 distinct days
            val baseDayMillis = E2eFixtures.epochMillis(2025, 1, 1, 8, 0) + day * 86_400_000L
            E2eFixtures.mediaItem(
                id = "scale-$i",
                dateTaken = baseDayMillis + (i % 20) * 60_000L
            )
        }

        val startNs = System.nanoTime()
        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue("1,200-item strip build must be fast (< 1000 ms, actual=${elapsedMs}ms)", elapsedMs < 1_000L)
        assertEquals(1_260, slots.size)
        val milestones = slots.filterIsInstance<AlbumStripSlot.DateMilestone>()
        val mediaSlots = slots.filterIsInstance<AlbumStripSlot.MediaSlot>()
        assertEquals(60, milestones.size)
        assertEquals(1_200, mediaSlots.size)
        assertEquals(1_200, milestones.sumOf { it.itemCountOnDay })
        assertEquals(slots.size, slots.map { it.slotKey }.toSet().size)
        assertEquals(1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 0))
        assertEquals(1_259, AlbumStripBuilder.slotIndexForMediaIndex(slots, 1_199))
    }

    @Test
    fun outOfBoundsAndNegativeIndicesClampSafelyWithoutThrowing() {
        val items = (0 until 5).map { idx ->
            E2eFixtures.mediaItem("idx-$idx", dateTaken = E2eFixtures.epochMillis(2025, 8, 20 + idx))
        }
        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)

        // slotIndexForMediaIndex invalid inputs -> -1
        for (badIdx in listOf(-100, -1, 5, 6, Int.MAX_VALUE)) {
            assertEquals(-1, AlbumStripBuilder.slotIndexForMediaIndex(slots, badIdx))
        }

        // nextMediaIndex & prevMediaIndex clamping & non-positive totals
        assertEquals(0, AlbumStripBuilder.nextMediaIndex(0, -5))
        assertEquals(0, AlbumStripBuilder.prevMediaIndex(0, -5))
        assertEquals(4, AlbumStripBuilder.nextMediaIndex(4, 5))
        assertEquals(4, AlbumStripBuilder.nextMediaIndex(99, 5))
        assertEquals(0, AlbumStripBuilder.prevMediaIndex(0, 5))
        assertEquals(0, AlbumStripBuilder.prevMediaIndex(-10, 5))
        assertEquals(1, AlbumStripBuilder.nextMediaIndex(-5, 5).coerceIn(0, 4))
    }
}
