package com.cista.app.domain.batch

import com.cista.app.data.local.TelegramConfig
import java.time.LocalTime
import java.util.Locale

object BackupScheduleWindow {

    /**
     * Checks whether [currentMinutes] (0..1439) falls inside [startMinutes, endMinutes).
     * Supports both same-day ranges (e.g. 09:00..18:00) and overnight ranges crossing midnight (e.g. 23:00..06:00).
     * If start == end, treats the window as active 24 hours.
     */
    fun isWithinWindow(
        currentMinutes: Int,
        startMinutes: Int,
        endMinutes: Int
    ): Boolean {
        val cur = ((currentMinutes % 1440) + 1440) % 1440
        val start = ((startMinutes % 1440) + 1440) % 1440
        val end = ((endMinutes % 1440) + 1440) % 1440
        if (start == end) return true
        return if (start < end) {
            cur in start until end
        } else {
            // Crosses midnight (e.g. 23:00 -> 06:00)
            cur >= start || cur < end
        }
    }

    fun isNowWithinConfigSchedule(
        config: TelegramConfig,
        now: LocalTime = LocalTime.now()
    ): Boolean {
        if (!config.autoBackupScheduleEnabled) return true
        val currentMinutes = now.hour * 60 + now.minute
        return isWithinWindow(
            currentMinutes = currentMinutes,
            startMinutes = config.autoBackupStartMinutes,
            endMinutes = config.autoBackupEndMinutes
        )
    }

    fun formatMinutes(minutes: Int): String {
        val safe = ((minutes % 1440) + 1440) % 1440
        val h = safe / 60
        val m = safe % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }
}
