package com.cista.app.domain

import androidx.compose.runtime.Immutable
import com.cista.app.data.local.MediaItemEntity
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId

@Immutable
sealed interface AlbumStripSlot {
    val slotKey: String

    @Immutable
    data class DateMilestone(
        override val slotKey: String,
        val date: LocalDate,
        val dayMonthLabel: String,
        val yearLabel: String,
        val firstMediaIndex: Int,
        val itemCountOnDay: Int
    ) : AlbumStripSlot

    @Immutable
    data class MediaSlot(
        override val slotKey: String,
        val mediaId: String,
        val mediaIndex: Int,
        val item: MediaItemEntity
    ) : AlbumStripSlot
}

/**
 * Pure-JVM builder for the horizontal DSi-inspired album filmstrip with inline
 * dark Date Milestone divider cards.
 */
object AlbumStripBuilder {

    private val SPANISH_MONTH_ABBR = mapOf(
        Month.JANUARY to "ENE",
        Month.FEBRUARY to "FEB",
        Month.MARCH to "MAR",
        Month.APRIL to "ABR",
        Month.MAY to "MAY",
        Month.JUNE to "JUN",
        Month.JULY to "JUL",
        Month.AUGUST to "AGO",
        Month.SEPTEMBER to "SEP",
        Month.OCTOBER to "OCT",
        Month.NOVEMBER to "NOV",
        Month.DECEMBER to "DIC"
    )

    fun build(
        items: List<MediaItemEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<AlbumStripSlot> {
        if (items.isEmpty()) return emptyList()

        val slots = ArrayList<AlbumStripSlot>(items.size + 16)
        var currentRunDate: LocalDate? = null
        var currentMilestoneIndex = -1
        var currentRunCount = 0
        var runOrdinal = 0

        for (i in items.indices) {
            val item = items[i]
            val localDate = Instant.ofEpochMilli(item.dateTaken).atZone(zoneId).toLocalDate()
            if (localDate != currentRunDate) {
                if (currentMilestoneIndex >= 0) {
                    val prev = slots[currentMilestoneIndex] as AlbumStripSlot.DateMilestone
                    slots[currentMilestoneIndex] = prev.copy(itemCountOnDay = currentRunCount)
                }
                currentRunDate = localDate
                currentRunCount = 0
                val monthAbbr = SPANISH_MONTH_ABBR[localDate.month] ?: localDate.month.name.take(3)
                val dayLabel = "${localDate.dayOfMonth} $monthAbbr"
                val key = "milestone_${runOrdinal}_${localDate}_${i}"
                runOrdinal++
                currentMilestoneIndex = slots.size
                slots.add(
                    AlbumStripSlot.DateMilestone(
                        slotKey = key,
                        date = localDate,
                        dayMonthLabel = dayLabel,
                        yearLabel = localDate.year.toString(),
                        firstMediaIndex = i,
                        itemCountOnDay = 1
                    )
                )
            }
            currentRunCount++
            slots.add(
                AlbumStripSlot.MediaSlot(
                    slotKey = "media_${i}_${item.id}",
                    mediaId = item.id,
                    mediaIndex = i,
                    item = item
                )
            )
        }

        if (currentMilestoneIndex >= 0) {
            val last = slots[currentMilestoneIndex] as AlbumStripSlot.DateMilestone
            slots[currentMilestoneIndex] = last.copy(itemCountOnDay = currentRunCount)
        }

        return slots
    }

    fun slotIndexForMediaIndex(slots: List<AlbumStripSlot>, mediaIndex: Int): Int {
        if (mediaIndex < 0 || slots.isEmpty()) return -1
        return slots.indexOfFirst { it is AlbumStripSlot.MediaSlot && it.mediaIndex == mediaIndex }
    }

    fun nextMediaIndex(currentIndex: Int, totalCount: Int): Int {
        if (totalCount <= 0) return 0
        val safeCurrent = currentIndex.coerceIn(0, totalCount - 1)
        return (safeCurrent + 1).coerceIn(0, totalCount - 1)
    }

    fun prevMediaIndex(currentIndex: Int, totalCount: Int): Int {
        if (totalCount <= 0) return 0
        val safeCurrent = currentIndex.coerceIn(0, totalCount - 1)
        return (safeCurrent - 1).coerceIn(0, totalCount - 1)
    }
}
