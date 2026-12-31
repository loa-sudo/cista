package com.cista.app.e2e.tier1

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.CistaDatabase
import com.cista.app.data.local.CistaTypeConverters
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.local.VirtualAlbumSummary
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.RoomMigrationHarness
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Tier 1 — F-E2E-9: Room v3 Migration, Schema Integrity & Chunked Bulk DAO Contracts.
 */
class T1_09_RoomV3MigrationAndBulkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun migration2To3ReplaysCleanlyOnRealSqlitePreservingExistingV2Rows() {
        val migration = CistaDatabase.MIGRATION_2_3
        assertEquals(2, migration.startVersion)
        assertEquals(3, migration.endVersion)

        val capturedSql = RoomMigrationHarness.captureMigrationSql(migration)
        assertTrue("MIGRATION_2_3 must execute SQL statements", capturedSql.isNotEmpty())

        val replay = RoomMigrationHarness.replayV2ToV3OnSqlite(
            workDir = tempFolder.newFolder("sqlite_v2_v3"),
            migrationSql = capturedSql
        )

        // All seeded v2 rows preserved
        assertEquals(2, replay.rowCounts["media_items"])
        assertEquals(1, replay.rowCounts["batch_jobs"])
        assertEquals(1, replay.rowCounts["virtual_albums"])
        assertEquals(1, replay.rowCounts["batch_sessions"])

        // Preserved values & v3 defaults verified
        assertEquals("HEART", replay.sampleChecks["v2_cloud_dsiMark"])
        assertEquals("CLOUD_ONLY", replay.sampleChecks["v2_cloud_syncState"])
        assertEquals("NULL", replay.sampleChecks["v2_cloud_localHdPreviewPath"])
        assertEquals("NULL", replay.sampleChecks["v2_job_sessionId"])
        assertEquals("1", replay.sampleChecks["v2_job_batchIndex"])
        assertEquals("1", replay.sampleChecks["v2_job_totalBatchesInSession"])
        assertEquals("0", replay.sampleChecks["v2_job_chargingOnly"])

        // Composite indices on media_items verified
        val mediaIndices = replay.indices["media_items"].orEmpty()
        assertTrue(
            "Expected composite index (isTrashed, dateTaken) on media_items, found $mediaIndices",
            mediaIndices.any { it.columns == listOf("isTrashed", "dateTaken") }
        )
        assertTrue(
            "Expected composite index (isTrashed, bucketName, dateTaken) on media_items, found $mediaIndices",
            mediaIndices.any { it.columns == listOf("isTrashed", "bucketName", "dateTaken") }
        )
    }

    @Test
    fun exportedRoomSchema3JsonMatchesMigratedSqliteDatabaseExactly() {
        val schema3 = RoomMigrationHarness.parseSchema3()
        assertEquals("Room exported schema version must be 3", 3, schema3.version)

        val mediaTable = schema3.tables["media_items"]
        assertNotNull("3.json must declare media_items table", mediaTable)
        assertTrue(
            "media_items must declare localHdPreviewPath column",
            mediaTable!!.columns.any { it.columnName == "localHdPreviewPath" && !it.notNull }
        )
        assertTrue(
            "media_items must declare composite index (isTrashed, dateTaken)",
            mediaTable.indices.any { it.columnNames == listOf("isTrashed", "dateTaken") }
        )
        assertTrue(
            "media_items must declare composite index (isTrashed, bucketName, dateTaken)",
            mediaTable.indices.any { it.columnNames == listOf("isTrashed", "bucketName", "dateTaken") }
        )

        val sessionsTable = schema3.tables["batch_sessions"]
        assertNotNull("3.json must declare batch_sessions table", sessionsTable)
        val requiredSessionCols = setOf(
            "id", "title", "direction", "status", "totalBatches", "completedBatches",
            "totalItems", "completedItems", "failedItems", "totalBytes", "transferredBytes",
            "wifiOnly", "chargingOnly", "createdAt", "updatedAt"
        )
        assertTrue(
            "batch_sessions missing required columns",
            sessionsTable!!.columns.map { it.columnName }.toSet().containsAll(requiredSessionCols)
        )

        // Cross-check real migrated SQLite DB against exported 3.json
        val capturedSql = RoomMigrationHarness.captureMigrationSql(CistaDatabase.MIGRATION_2_3)
        val replay = RoomMigrationHarness.replayV2ToV3OnSqlite(
            workDir = tempFolder.newFolder("sqlite_schema3_crosscheck"),
            migrationSql = capturedSql
        )
        val mismatches = RoomMigrationHarness.crossCheckMigratedSqliteAgainstSchema3(schema3, replay)
        assertTrue(
            "MIGRATION_2_3 SQLite output diverges from Room exported 3.json:\n${mismatches.joinToString("\n")}",
            mismatches.isEmpty()
        )
    }

    @Test
    fun batchSessionEntityAndBatchSessionStatusCoverAllFiveLifecycleStates() {
        val statuses = BatchSessionStatus.entries
        assertEquals(
            listOf(
                BatchSessionStatus.RUNNING,
                BatchSessionStatus.PAUSED,
                BatchSessionStatus.COMPLETED,
                BatchSessionStatus.PARTIAL_FAILED,
                BatchSessionStatus.CANCELLED
            ),
            statuses
        )

        val session = E2eFixtures.batchSession(
            id = "sess-42",
            title = "Vacaciones Completo",
            direction = BatchDirection.UPLOAD,
            status = BatchSessionStatus.RUNNING,
            totalBatches = 6,
            completedBatches = 2,
            totalItems = 541,
            completedItems = 200,
            failedItems = 1,
            totalBytes = 2_000_000_000L,
            transferredBytes = 700_000_000L,
            wifiOnly = true,
            chargingOnly = true
        )
        assertEquals("sess-42", session.id)
        assertEquals(6, session.totalBatches)
        assertEquals(2, session.completedBatches)
        assertTrue(session.wifiOnly)
        assertTrue(session.chargingOnly)
    }

    @Test
    fun batchJobEntityAndVirtualAlbumSummaryExposeV3SessionAndCoverFields() {
        val job = E2eFixtures.batchJob(
            id = "job-sub-3",
            sessionId = "sess-42",
            batchIndex = 3,
            totalBatchesInSession = 6,
            chargingOnly = true
        )
        assertEquals("sess-42", job.sessionId)
        assertEquals(3, job.batchIndex)
        assertEquals(6, job.totalBatchesInSession)
        assertTrue(job.chargingOnly)

        val summary = VirtualAlbumSummary(
            albumId = "alb-1",
            name = "Recuerdos DSi",
            createdAt = 1_756_200_000_000L,
            itemCount = 48,
            backedUpCount = 40,
            totalBytes = 180_000_000L,
            coverMediaId = "media-cover-48"
        )
        assertEquals("media-cover-48", summary.coverMediaId)
        assertEquals(48, summary.itemCount)
        assertEquals(40, summary.backedUpCount)
    }

    @Test
    fun cistaTypeConvertersRoundTripsAllEnumsIncludingBatchSessionStatus() {
        val conv = CistaTypeConverters()
        for (v in MediaType.entries) assertEquals(v, conv.toMediaType(conv.fromMediaType(v)))
        for (v in SyncState.entries) assertEquals(v, conv.toSyncState(conv.fromSyncState(v)))
        for (v in DsiMark.entries) assertEquals(v, conv.toDsiMark(conv.fromDsiMark(v)))
        for (v in BatchDirection.entries) assertEquals(v, conv.toBatchDirection(conv.fromBatchDirection(v)))
        for (v in BatchSortOrder.entries) assertEquals(v, conv.toBatchSortOrder(conv.fromBatchSortOrder(v)))
        for (v in BatchStatus.entries) assertEquals(v, conv.toBatchStatus(conv.fromBatchStatus(v)))
        for (v in BatchSessionStatus.entries) {
            assertEquals(v, conv.toBatchSessionStatus(conv.fromBatchSessionStatus(v)))
        }
    }

    @Test
    fun mediaDaoChunkedBulkMethodsSplitOver999IdsIntoMax500ItemChunks() = runTest {
        val recorder = RoomMigrationHarness.ChunkedMediaDaoRecorder()
        val ids = (1..1_250).map { "media-$it" }

        recorder.dao.updateSyncStateBatch(ids, SyncState.QUEUED, null)
        assertEquals("1250 IDs must split into 3 chunks of <=500", 3, recorder.calls.size)
        assertEquals(listOf(500, 500, 250), recorder.calls.map { it.ids.size })
        assertEquals(ids, recorder.calls.flatMap { it.ids })

        recorder.clear()
        recorder.dao.markLocalFreedBatch(ids)
        assertEquals(3, recorder.calls.size)
        assertEquals(listOf(500, 500, 250), recorder.calls.map { it.ids.size })
        assertEquals(ids, recorder.calls.flatMap { it.ids })

        recorder.clear()
        recorder.dao.setDsiMarkBatch(ids, DsiMark.STAR)
        assertEquals(3, recorder.calls.size)
        assertEquals(listOf(500, 500, 250), recorder.calls.map { it.ids.size })
        assertEquals(ids, recorder.calls.flatMap { it.ids })
    }
}
