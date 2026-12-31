package com.cista.app.e2e.tier4

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.CistaConfig
import com.cista.app.data.local.CistaDatabase
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.TelegramCaptionFormatter
import com.cista.app.data.telegram.FileChunker
import com.cista.app.domain.batch.BackupScheduleWindow
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.RoomMigrationHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Tier 4 — End-to-End Application Journey #6:
 * Overnight automated backup schedule (23:00-06:00), folder planning rejecting trashed/queued/oversize
 * items, EXIF GPS privacy defaults vs opt-in, and Room v3 SQLite migration & `batch_sessions`
 * persistence verification.
 */
class T4_06_OvernightAutoBackupAndPrivacyE2eTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun overnightAutoBackupSchedulePrivacyAndRoomV3SessionPersistenceEndToEnd() {
        // 1. Validate overnight auto-backup schedule across midnight boundaries
        val autoConfig = CistaConfig(
            autoBackupWifiEnabled = true,
            autoBackupWifiOnly = true,
            autoBackupChargingOnly = true,
            autoBackupScheduleEnabled = true,
            autoBackupStartMinutes = 23 * 60,
            autoBackupEndMinutes = 6 * 60,
            includeGpsInCaption = false
        )
        assertFalse("22:59 must be outside 23:00-06:00 window", BackupScheduleWindow.isNowWithinConfigSchedule(autoConfig, LocalTime.of(22, 59)))
        assertTrue("23:00 must be inside 23:00-06:00 window", BackupScheduleWindow.isNowWithinConfigSchedule(autoConfig, LocalTime.of(23, 0)))
        assertTrue("02:15 must be inside overnight window", BackupScheduleWindow.isNowWithinConfigSchedule(autoConfig, LocalTime.of(2, 15)))
        assertFalse("06:00 must close overnight window", BackupScheduleWindow.isNowWithinConfigSchedule(autoConfig, LocalTime.of(6, 0)))
        assertEquals("23:00", BackupScheduleWindow.formatMinutes(autoConfig.autoBackupStartMinutes))
        assertEquals("06:00", BackupScheduleWindow.formatMinutes(autoConfig.autoBackupEndMinutes))

        // 2. Plan folder backup rejecting trashed, QUEUED, other-folder, and >2 GiB oversize video
        val library = listOf(
            E2eFixtures.mediaItem("ok-1", fileName = "home_<private>&1.jpg", bucketName = "Cámara", sizeBytes = 4L * 1024L * 1024L, syncState = SyncState.LOCAL_ONLY),
            E2eFixtures.mediaItem("ok-2", fileName = "home_2.jpg", bucketName = "Cámara", sizeBytes = 3L * 1024L * 1024L, syncState = SyncState.FAILED),
            E2eFixtures.mediaItem("skip-queued", bucketName = "Cámara", syncState = SyncState.QUEUED),
            E2eFixtures.mediaItem("skip-trashed", bucketName = "Cámara", isTrashed = true),
            E2eFixtures.mediaItem("skip-other", bucketName = "Capturas", syncState = SyncState.LOCAL_ONLY),
            E2eFixtures.mediaItem("skip-oversize", fileName = "raw_3gb.mov", bucketName = "Cámara", sizeBytes = FileChunker.MAX_SUPPORTED_FILE_BYTES + 1024L)
        )

        val singlePreview = BatchPlanner.plan(
            allMedia = library,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD, bucketNames = setOf("Cámara"))
        )
        assertEquals(1, singlePreview.skippedUnsupportedOversizeCount)

        val plannedBatches = BatchPlanner.planAllBatches(
            allMedia = library,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD, bucketNames = setOf("Cámara"))
        )
        assertEquals(1, plannedBatches.size)
        assertEquals(setOf("ok-1", "ok-2"), plannedBatches[0].selectedItems.map { it.id }.toSet())

        // 3. Verify EXIF GPS privacy default (off) vs explicit opt-in (on) with HTML escaping
        val homeMeta = E2eFixtures.richMetadata(
            fileName = "home_<private>&1.jpg",
            latitude = 10.49123,
            longitude = -66.85432
        )
        val defaultCaption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = homeMeta,
            includeGps = autoConfig.includeGpsInCaption,
            zoneId = ZoneOffset.UTC
        )
        assertTrue(defaultCaption.contains("home_&lt;private&gt;&amp;1.jpg"))
        assertFalse("GPS latitude must NOT leak when includeGpsInCaption=false", defaultCaption.contains("10.49123"))
        assertFalse("Ubicación block must NOT appear by default", defaultCaption.contains("Ubicación"))

        val optInCaption = TelegramCaptionFormatter.formatPrimaryCaption(
            meta = homeMeta,
            includeGps = true,
            zoneId = ZoneOffset.UTC
        )
        assertTrue(optInCaption.contains("<b>Ubicación</b>"))
        assertTrue(optInCaption.contains("10.49123, -66.85432"))

        // 4. Verify Room v3 migration & batch_sessions schema support chargingOnly + wifiOnly persistence
        val session = E2eFixtures.batchSession(
            id = "auto-night-1",
            title = "Respaldo automático nocturno",
            status = BatchSessionStatus.RUNNING,
            totalBatches = 1,
            totalItems = 2,
            totalBytes = plannedBatches[0].totalBytes,
            wifiOnly = autoConfig.autoBackupWifiOnly,
            chargingOnly = autoConfig.autoBackupChargingOnly
        )
        assertTrue(session.wifiOnly && session.chargingOnly)

        val sql = RoomMigrationHarness.captureMigrationSql(CistaDatabase.MIGRATION_2_3)
        val replay = RoomMigrationHarness.replayV2ToV3OnSqlite(tempFolder.newFolder("overnight_sqlite"), sql)
        val schema3 = RoomMigrationHarness.parseSchema3()
        val mismatches = RoomMigrationHarness.crossCheckMigratedSqliteAgainstSchema3(schema3, replay)
        assertTrue("Room v3 migration mismatch:\n${mismatches.joinToString("\n")}", mismatches.isEmpty())
    }
}
