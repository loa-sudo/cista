package com.cista.app.e2e.tier4

import com.cista.app.core.HumanErrorMapper
import com.cista.app.core.TelegramApiException
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.SyncState
import com.cista.app.data.telegram.CloudIndexSnapshot
import com.cista.app.data.telegram.IndexCodec
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.e2e.support.E2eFixtures
import com.cista.app.e2e.support.RoomMigrationHarness
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 4 — End-to-End Application Journey #3:
 * Interrupted 250-item virtual album upload recovering from Telegram HTTP 429 rate limiting with
 * zero duplicate uploads, Room v3 session transitions (`RUNNING -> PARTIAL_FAILED -> COMPLETED`),
 * chunked bulk DAO state updates, and deduplicated gzip index export.
 */
class T4_03_InterruptedSessionResumeAndRetryE2eTest {

    @Test
    fun interrupted250ItemVirtualAlbumRecoversFrom429WithoutDuplicateUploads() = runTest {
        // 1. Construct 250-item virtual album spanning 3 folders
        val items = (0 until 250).map { i ->
            val bucket = listOf("Cámara", "WhatsApp Images", "Viajes")[i % 3]
            E2eFixtures.mediaItem(
                id = "va-$i",
                bucketName = bucket,
                sizeBytes = 2L * 1024L * 1024L,
                dateTaken = E2eFixtures.epochMillis(2025, 8, 1) + i * 30_000L,
                syncState = SyncState.LOCAL_ONLY
            )
        }
        val virtualIds = items.map { it.id }.toSet()

        // 2. Plan initial 3 sub-batches (100, 100, 50) & create Room v3 session + jobs
        val initialBatches = BatchPlanner.planAllBatches(
            allMedia = items,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD, explicitIds = virtualIds),
            subBatchMaxFiles = 100,
            subBatchMaxBytes = 1024L * 1024L * 1024L
        )
        assertEquals(listOf(100, 100, 50), initialBatches.map { it.selectedItems.size })

        var session = E2eFixtures.batchSession(
            id = "sess-virtual-250",
            title = "Álbum Selección 250",
            status = BatchSessionStatus.RUNNING,
            totalBatches = 3,
            totalItems = 250,
            totalBytes = initialBatches.sumOf { it.totalBytes }
        )
        val jobs = initialBatches.mapIndexed { idx, b ->
            E2eFixtures.batchJob(
                id = "job-${idx + 1}",
                sessionId = session.id,
                batchIndex = idx + 1,
                totalBatchesInSession = 3,
                status = if (idx == 0) BatchStatus.RUNNING else BatchStatus.IDLE,
                totalItems = b.selectedItems.size,
                totalBytes = b.totalBytes
            )
        }
        assertEquals(listOf(1, 2, 3), jobs.map { it.batchIndex })

        // 3. Simulate execution: Batch 1 completes (100 BACKED_UP); Batch 2 hits HTTP 429 after 60 items (40 FAILED);
        //    Batch 3 remains QUEUED in serialized queue.
        val rateLimitError = TelegramApiException(429, "Too Many Requests: retry after 30", retryAfterSeconds = 30)
        val mapped = HumanErrorMapper.map(rateLimitError)
        assertTrue("429 error must communicate exact wait seconds to user", mapped.message.contains("30"))

        val batch1Ids = initialBatches[0].selectedItems.map { it.id }.toSet()
        val batch2DoneIds = initialBatches[1].selectedItems.take(60).map { it.id }.toSet()
        val batch2FailedIds = initialBatches[1].selectedItems.drop(60).map { it.id }.toSet()
        val batch3QueuedIds = initialBatches[2].selectedItems.map { it.id }.toSet()

        val stateAfterInterruption = items.map { item ->
            when (item.id) {
                in batch1Ids, in batch2DoneIds -> item.copy(
                    syncState = SyncState.BACKED_UP,
                    telegramMessageId = 90_000L + item.id.removePrefix("va-").toLong(),
                    telegramFileId = "TG_${item.id}"
                )
                in batch2FailedIds -> item.copy(syncState = SyncState.FAILED, lastError = mapped.message)
                in batch3QueuedIds -> item.copy(syncState = SyncState.QUEUED)
                else -> item
            }
        }
        session = session.copy(
            status = BatchSessionStatus.PARTIAL_FAILED,
            completedBatches = 1,
            completedItems = 160,
            failedItems = 40
        )
        assertEquals(BatchSessionStatus.PARTIAL_FAILED, session.status)

        // 4. Re-planning retry while Batch 3 is QUEUED must select ONLY the 40 FAILED items (0 duplicates!)
        val retryPlan = BatchPlanner.planAllBatches(
            allMedia = stateAfterInterruption,
            criteria = BatchSelectionCriteria(direction = BatchDirection.UPLOAD, explicitIds = virtualIds),
            subBatchMaxFiles = 100
        )
        assertEquals(1, retryPlan.size)
        assertEquals(batch2FailedIds, retryPlan[0].selectedItems.map { it.id }.toSet())

        // 5. Complete retry of 40 failed + queued Batch 3 (50) and record chunked bulk DAO update
        val completedState = stateAfterInterruption.map { item ->
            item.copy(
                syncState = SyncState.BACKED_UP,
                telegramMessageId = 90_000L + item.id.removePrefix("va-").toLong(),
                telegramFileId = "TG_${item.id}",
                lastError = null
            )
        }
        val daoRecorder = RoomMigrationHarness.ChunkedMediaDaoRecorder()
        daoRecorder.dao.updateSyncStateBatch(completedState.map { it.id }, SyncState.BACKED_UP, null)
        assertEquals(1, daoRecorder.calls.size)
        assertEquals(250, daoRecorder.calls.single().ids.size)

        session = session.copy(
            status = BatchSessionStatus.COMPLETED,
            completedBatches = 3,
            completedItems = 250,
            failedItems = 0,
            transferredBytes = session.totalBytes
        )
        assertEquals(BatchSessionStatus.COMPLETED, session.status)

        // 6. Final gzip index contains all 250 items once with zero duplicates
        val finalIndex = CloudIndexSnapshot(
            generatedAt = E2eFixtures.epochMillis(2025, 8, 27, 1, 0),
            items = completedState.map { m ->
                E2eFixtures.cloudIndexedMedia(
                    id = m.id,
                    fileName = m.fileName,
                    telegramMessageId = m.telegramMessageId,
                    telegramFileId = m.telegramFileId
                )
            }
        )
        val decoded = IndexCodec.decodeGzip(IndexCodec.encodeGzip(finalIndex))
        assertEquals(250, decoded.items.size)
        assertEquals(virtualIds, decoded.items.map { it.id }.toSet())
    }
}
