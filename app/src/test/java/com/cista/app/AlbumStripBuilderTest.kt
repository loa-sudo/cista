package com.cista.app

import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.AlbumStripSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class AlbumStripBuilderTest {

    private fun item(id: String, year: Int, month: Int, day: Int, hour: Int = 12): MediaItemEntity {
        val ts = LocalDateTime.of(year, month, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        return MediaItemEntity(
            id = id,
            fileName = "$id.jpg",
            mimeType = "image/jpeg",
            mediaType = MediaType.PHOTO,
            sizeBytes = 1024L,
            width = 1000,
            height = 1000,
            dateTaken = ts,
            dateAdded = ts,
            bucketName = "Camera",
            syncState = SyncState.LOCAL_ONLY
        )
    }

    @Test
    fun buildsSpanishMilestonesAndMapsIndicesAccurately() {
        val items = listOf(
            item("p0", 2025, 8, 26, 9),
            item("p1", 2025, 8, 26, 15),
            item("p2", 2025, 12, 31, 20),
            item("p3", 2026, 1, 1, 10)
        )
        val slots = AlbumStripBuilder.build(items, ZoneOffset.UTC)
        assertEquals(7, slots.size)

        val m0 = slots[0] as AlbumStripSlot.DateMilestone
        assertEquals("26 AGO", m0.dayMonthLabel)
        assertEquals("2025", m0.yearLabel)
        assertEquals(0, m0.firstMediaIndex)
        assertEquals(2, m0.itemCountOnDay)

        val m2 = slots[5] as AlbumStripSlot.DateMilestone
        assertEquals("1 ENE", m2.dayMonthLabel)
        assertEquals("2026", m2.yearLabel)
        assertEquals(3, m2.firstMediaIndex)
        assertEquals(1, m2.itemCountOnDay)

        assertEquals(1, AlbumStripBuilder.slotIndexForMediaIndex(slots, 0))
        assertEquals(2, AlbumStripBuilder.slotIndexForMediaIndex(slots, 1))
        assertEquals(4, AlbumStripBuilder.slotIndexForMediaIndex(slots, 2))
        assertEquals(6, AlbumStripBuilder.slotIndexForMediaIndex(slots, 3))
        assertEquals(slots.size, slots.map { it.slotKey }.toSet().size)
    }

    @Test
    fun clampsEmptyAndBoundaryNavigation() {
        assertTrue(AlbumStripBuilder.build(emptyList(), ZoneOffset.UTC).isEmpty())
        assertEquals(-1, AlbumStripBuilder.slotIndexForMediaIndex(emptyList(), 0))
        assertEquals(0, AlbumStripBuilder.nextMediaIndex(0, 0))
        assertEquals(0, AlbumStripBuilder.prevMediaIndex(0, 0))
        assertEquals(4, AlbumStripBuilder.nextMediaIndex(4, 5))
        assertEquals(0, AlbumStripBuilder.prevMediaIndex(0, 5))
    }
}
