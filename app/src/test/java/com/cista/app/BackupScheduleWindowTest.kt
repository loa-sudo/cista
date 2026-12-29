package com.cista.app

import com.cista.app.domain.batch.BackupScheduleWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupScheduleWindowTest {

    @Test
    fun `handles same-day backup schedule window accurately`() {
        val start = 9 * 60  // 09:00
        val end = 17 * 60   // 17:00
        assertFalse(BackupScheduleWindow.isWithinWindow(8 * 60 + 59, start, end))
        assertTrue(BackupScheduleWindow.isWithinWindow(9 * 60, start, end))
        assertTrue(BackupScheduleWindow.isWithinWindow(13 * 60 + 30, start, end))
        assertFalse(BackupScheduleWindow.isWithinWindow(17 * 60, start, end))
    }

    @Test
    fun `handles overnight schedule window crossing midnight accurately`() {
        val start = 23 * 60 // 23:00
        val end = 6 * 60    // 06:00
        assertFalse(BackupScheduleWindow.isWithinWindow(22 * 60 + 59, start, end))
        assertTrue(BackupScheduleWindow.isWithinWindow(23 * 60, start, end))
        assertTrue(BackupScheduleWindow.isWithinWindow(0 * 60 + 15, start, end))
        assertTrue(BackupScheduleWindow.isWithinWindow(5 * 60 + 59, start, end))
        assertFalse(BackupScheduleWindow.isWithinWindow(6 * 60, start, end))
        assertFalse(BackupScheduleWindow.isWithinWindow(14 * 60, start, end))
    }

    @Test
    fun `formats minutes as HH colon mm and treats equal bounds as 24h active`() {
        assertEquals("23:00", BackupScheduleWindow.formatMinutes(23 * 60))
        assertEquals("06:05", BackupScheduleWindow.formatMinutes(6 * 60 + 5))
        assertTrue(BackupScheduleWindow.isWithinWindow(15 * 60, 0, 0))
    }
}
