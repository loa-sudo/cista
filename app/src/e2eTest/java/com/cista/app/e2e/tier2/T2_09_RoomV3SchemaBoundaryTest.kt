package com.cista.app.e2e.tier2

import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.CistaDatabase
import com.cista.app.data.local.CistaTypeConverters
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.SyncState
import com.cista.app.data.local.VirtualAlbumSummary
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.RoomMigrationHarness
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 2 — F-E2E-9: Room v3 Migration & Chunked Bulk Data Boundary & Negative Cases.
 */
class T2_09_RoomV3SchemaBoundaryTest {

    @Test
    fun migrationChain1To2To3IsContinuousAndNonDestructive() {
        val m12 = CistaDatabase.MIGRATION_1_2
        val m23 = CistaDatabase.MIGRATION_2_3

        assertEquals(1, m12.startVersion)
        assertEquals(2, m12.endVersion)
        assertEquals(2, m23.startVersion)
        assertEquals(3, m23.endVersion)

        val sql23 = RoomMigrationHarness.captureMigrationSql(m23)
        assertTrue("MIGRATION_2_3 must emit DDL statements", sql23.isNotEmpty())

        for (stmt in sql23) {
            val upper = stmt.uppercase()
            assertFalse("MIGRATION_2_3 must never DROP existing user tables: $stmt", upper.contains("DROP TABLE"))
            assertFalse("MIGRATION_2_3 must never wipe media_items: $stmt", upper.contains("DELETE FROM MEDIA_ITEMS"))
        }
        assertTrue(
            "MIGRATION_2_3 must create batch_sessions table",
            sql23.any { it.contains("CREATE TABLE", ignoreCase = true) && it.contains("batch_sessions", ignoreCase = true) }
        )
        assertTrue(
            "MIGRATION_2_3 must add localHdPreviewPath column",
            sql23.any { it.contains("localHdPreviewPath", ignoreCase = true) }
        )
    }

    @Test
    fun chunkedBulkDaoMethodsHandleZeroOneExact500And501BoundaryIds() = runTest {
        val recorder = RoomMigrationHarness.ChunkedMediaDaoRecorder()

        // 0 IDs -> 0 underlying SQL calls
        recorder.dao.markLocalFreedBatch(emptyList())
        assertEquals(0, recorder.calls.size)

        // 1 ID -> 1 chunk of size 1
        recorder.clear()
        recorder.dao.markLocalFreedBatch(listOf("only-1"))
        assertEquals(listOf(1), recorder.calls.map { it.ids.size })

        // Exact 500 IDs -> 1 chunk of 500
        recorder.clear()
        val ids500 = (1..500).map { "m-$it" }
        recorder.dao.updateSyncStateBatch(ids500, SyncState.BACKED_UP, null)
        assertEquals(listOf(500), recorder.calls.map { it.ids.size })

        // 501 IDs -> 2 chunks [500, 1]
        recorder.clear()
        val ids501 = (1..501).map { "m-$it" }
        recorder.dao.setDsiMarkBatch(ids501, DsiMark.CLOVER)
        assertEquals(listOf(500, 1), recorder.calls.map { it.ids.size })

        // 2,001 IDs (> 2x SQLite 999 bind-var limit) -> 5 chunks [500, 500, 500, 500, 1]
        recorder.clear()
        val ids2001 = (1..2_001).map { "m-$it" }
        recorder.dao.markLocalFreedBatch(ids2001)
        assertEquals(listOf(500, 500, 500, 500, 1), recorder.calls.map { it.ids.size })
        assertTrue(recorder.calls.all { it.ids.size < 999 })
        assertEquals(ids2001, recorder.calls.flatMap { it.ids })
    }

    @Test
    fun cistaTypeConvertersSafelyFallBackOnUnknownDsiMarkAndPreserveAllBatchSessionStates() {
        val conv = CistaTypeConverters()
        assertEquals(DsiMark.NONE, conv.toDsiMark("CORRUPTED_OR_FUTURE_MARK"))
        assertEquals(DsiMark.NONE, conv.toDsiMark(""))

        val encodedStatuses = BatchSessionStatus.entries.map { conv.fromBatchSessionStatus(it) }
        assertEquals(BatchSessionStatus.entries.size, encodedStatuses.toSet().size)
        for (raw in encodedStatuses) {
            assertEquals(raw, conv.fromBatchSessionStatus(conv.toBatchSessionStatus(raw)))
        }
    }

    @Test
    fun virtualAlbumSummarySupportsEmptyAlbumWithNullCoverMediaId() {
        val emptyAlbum = VirtualAlbumSummary(
            albumId = "alb-empty",
            name = "Álbum Vacío",
            createdAt = 1_756_200_000_000L,
            itemCount = 0,
            backedUpCount = 0,
            totalBytes = 0L,
            coverMediaId = null
        )
        assertNull(emptyAlbum.coverMediaId)
        assertEquals(0, emptyAlbum.itemCount)
        assertEquals(0L, emptyAlbum.totalBytes)
    }

    @Test
    fun batchJobEntityDefaultSessionColumnsPreserveBackwardCompatibilityForSingleBatches() {
        val singleJob = E2eFixtures.batchJob(
            id = "legacy-single-job",
            title = "Lote manual",
            totalItems = 25,
            totalBytes = 60_000_000L
        )
        assertNull(singleJob.sessionId)
        assertEquals(1, singleJob.batchIndex)
        assertEquals(1, singleJob.totalBatchesInSession)
        assertFalse(singleJob.chargingOnly)
    }
}
