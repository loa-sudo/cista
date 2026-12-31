package com.cista.app

import com.cista.app.data.local.DeviceAlbumSummary
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaDao
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.SQLITE_IN_CHUNK_SIZE
import com.cista.app.data.local.SyncState
import com.cista.app.data.local.VisualAnalysisUpdate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDaoBatchChunkingTest {

    private val boundaryCases = listOf(
        0 to 0,
        1 to 1,
        499 to 1,
        500 to 1,
        501 to 2,
        1000 to 2,
        1250 to 3
    )

    @Test
    fun updateSyncStateBatchChunksAt500Boundary() = runTest {
        boundaryCases.forEach { (count, expectedChunks) ->
            val dao = RecordingMediaDao()
            val ids = (1..count).map { "id_$it" }

            dao.updateSyncStateBatch(ids, SyncState.QUEUED, "err")

            assertChunking("updateSyncStateBatch($count)", ids, expectedChunks, dao.syncStateChunks)
            assertTrue(dao.syncStateArgs.all { it == (SyncState.QUEUED to "err") })
        }
    }

    @Test
    fun updateSyncStateIfCurrentBatchChunksAt500Boundary() = runTest {
        boundaryCases.forEach { (count, expectedChunks) ->
            val dao = RecordingMediaDao()
            val ids = (1..count).map { "id_$it" }

            dao.updateSyncStateIfCurrentBatch(ids, SyncState.QUEUED, SyncState.LOCAL_ONLY, null)

            assertChunking("updateSyncStateIfCurrentBatch($count)", ids, expectedChunks, dao.syncStateIfCurrentChunks)
            assertTrue(dao.syncStateIfCurrentArgs.all { it == Triple(SyncState.QUEUED, SyncState.LOCAL_ONLY, null) })
        }
    }

    @Test
    fun markLocalFreedAndMarkLocalFreedBatchChunkAt500Boundary() = runTest {
        boundaryCases.forEach { (count, expectedChunks) ->
            val ids = (1..count).map { "id_$it" }

            val daoBatch = RecordingMediaDao()
            daoBatch.markLocalFreedBatch(ids)
            assertChunking("markLocalFreedBatch($count)", ids, expectedChunks, daoBatch.markLocalFreedChunks)

            val daoCompat = RecordingMediaDao()
            daoCompat.markLocalFreed(ids)
            assertChunking("markLocalFreed($count)", ids, expectedChunks, daoCompat.markLocalFreedChunks)
        }
    }

    @Test
    fun setDsiMarkBatchAndSetDsiMarkForIdsChunkAt500BoundaryAndDeriveIsFav() = runTest {
        boundaryCases.forEach { (count, expectedChunks) ->
            val ids = (1..count).map { "id_$it" }

            // HEART -> isFav = true
            val daoHeart = RecordingMediaDao()
            daoHeart.setDsiMarkBatch(ids, DsiMark.HEART)
            assertChunking("setDsiMarkBatch(HEART, $count)", ids, expectedChunks, daoHeart.dsiMarkChunks)
            assertTrue(daoHeart.dsiMarkArgs.all { it == (DsiMark.HEART to true) })

            // STAR -> isFav = false
            val daoStar = RecordingMediaDao()
            daoStar.setDsiMarkBatch(ids, DsiMark.STAR)
            assertChunking("setDsiMarkBatch(STAR, $count)", ids, expectedChunks, daoStar.dsiMarkChunks)
            assertTrue(daoStar.dsiMarkArgs.all { it == (DsiMark.STAR to false) })

            // Legacy compat setDsiMarkForIds
            val daoCompat = RecordingMediaDao()
            daoCompat.setDsiMarkForIds(ids, DsiMark.CLOVER, false)
            assertChunking("setDsiMarkForIds(CLOVER, $count)", ids, expectedChunks, daoCompat.dsiMarkChunks)
            assertTrue(daoCompat.dsiMarkArgs.all { it == (DsiMark.CLOVER to false) })
        }
    }

    @Test
    fun trashRestoreAndDeleteByIdsChunkAt500Boundary() = runTest {
        boundaryCases.forEach { (count, expectedChunks) ->
            val ids = (1..count).map { "id_$it" }

            val daoTrash = RecordingMediaDao()
            daoTrash.moveToTrash(ids, 1_700_000_000_000L)
            assertChunking("moveToTrash($count)", ids, expectedChunks, daoTrash.moveToTrashChunks)

            val daoRestore = RecordingMediaDao()
            daoRestore.restoreFromTrash(ids)
            assertChunking("restoreFromTrash($count)", ids, expectedChunks, daoRestore.restoreFromTrashChunks)

            val daoDelete = RecordingMediaDao()
            daoDelete.deleteByIds(ids)
            assertChunking("deleteByIds($count)", ids, expectedChunks, daoDelete.deleteByIdsChunks)
        }
    }

    @Test
    fun updateVisualAnalysisBatchSkipsEmptyAndAppliesAllInOrder() = runTest {
        val dao = RecordingMediaDao()
        dao.updateVisualAnalysisBatch(emptyList())
        assertTrue(dao.visualUpdates.isEmpty())

        val updates = listOf(
            VisualAnalysisUpdate("m1", "BLUE", "playa,mar", 100L),
            VisualAnalysisUpdate("m2", "GREEN", "bosque", 200L)
        )
        dao.updateVisualAnalysisBatch(updates)
        assertEquals(updates, dao.visualUpdates)
    }

    private fun assertChunking(
        label: String,
        inputIds: List<String>,
        expectedChunks: Int,
        recordedChunks: List<List<String>>
    ) {
        assertEquals("$label: chunk count mismatch", expectedChunks, recordedChunks.size)
        recordedChunks.forEach { chunk ->
            assertTrue("$label: chunk size ${chunk.size} exceeded $SQLITE_IN_CHUNK_SIZE", chunk.size in 1..SQLITE_IN_CHUNK_SIZE)
        }
        assertEquals("$label: flattened IDs mismatch", inputIds, recordedChunks.flatten())
    }

    private class RecordingMediaDao : MediaDao {
        val syncStateChunks = mutableListOf<List<String>>()
        val syncStateArgs = mutableListOf<Pair<SyncState, String?>>()

        val syncStateIfCurrentChunks = mutableListOf<List<String>>()
        val syncStateIfCurrentArgs = mutableListOf<Triple<SyncState, SyncState, String?>>()

        val markLocalFreedChunks = mutableListOf<List<String>>()
        val dsiMarkChunks = mutableListOf<List<String>>()
        val dsiMarkArgs = mutableListOf<Pair<DsiMark, Boolean>>()
        val moveToTrashChunks = mutableListOf<List<String>>()
        val restoreFromTrashChunks = mutableListOf<List<String>>()
        val deleteByIdsChunks = mutableListOf<List<String>>()
        val visualUpdates = mutableListOf<VisualAnalysisUpdate>()

        override suspend fun updateSyncStateChunk(ids: List<String>, state: SyncState, error: String?) {
            syncStateChunks += ids.toList()
            syncStateArgs += (state to error)
        }

        override suspend fun updateSyncStateIfCurrentChunk(
            ids: List<String>,
            expectedState: SyncState,
            newState: SyncState,
            error: String?
        ) {
            syncStateIfCurrentChunks += ids.toList()
            syncStateIfCurrentArgs += Triple(expectedState, newState, error)
        }

        override suspend fun markLocalFreedChunk(ids: List<String>) {
            markLocalFreedChunks += ids.toList()
        }

        override suspend fun setDsiMarkForIdsChunk(ids: List<String>, mark: DsiMark, isFav: Boolean) {
            dsiMarkChunks += ids.toList()
            dsiMarkArgs += (mark to isFav)
        }

        override suspend fun moveToTrashChunk(ids: List<String>, trashedAt: Long) {
            moveToTrashChunks += ids.toList()
        }

        override suspend fun restoreFromTrashChunk(ids: List<String>) {
            restoreFromTrashChunks += ids.toList()
        }

        override suspend fun deleteByIdsChunk(ids: List<String>) {
            deleteByIdsChunks += ids.toList()
        }

        override suspend fun updateVisualAnalysis(id: String, color: String?, labelsCsv: String, analyzedAt: Long) {
            visualUpdates += VisualAnalysisUpdate(id, color, labelsCsv, analyzedAt)
        }

        // Unused DAO methods in chunking tests
        override fun observeActiveMedia(): Flow<List<MediaItemEntity>> = emptyFlow()
        override fun observeTrashedMedia(): Flow<List<MediaItemEntity>> = emptyFlow()
        override fun observeById(id: String): Flow<MediaItemEntity?> = emptyFlow()
        override suspend fun getById(id: String): MediaItemEntity? = null
        override suspend fun getByLocalUri(localUri: String): MediaItemEntity? = null
        override suspend fun findBackedUpByHash(sha256: String): MediaItemEntity? = null
        override suspend fun getAllActive(): List<MediaItemEntity> = emptyList()
        override suspend fun getAllBackedUp(): List<MediaItemEntity> = emptyList()
        override suspend fun getUnanalyzedMedia(): List<MediaItemEntity> = emptyList()
        override fun observeFreeableLocalMedia(): Flow<List<MediaItemEntity>> = emptyFlow()
        override suspend fun getFreeableLocalMedia(): List<MediaItemEntity> = emptyList()
        override fun observeDeviceAlbums(): Flow<List<DeviceAlbumSummary>> = emptyFlow()
        override suspend fun upsert(item: MediaItemEntity) = Unit
        override suspend fun upsertAll(items: List<MediaItemEntity>) = Unit
        override suspend fun update(item: MediaItemEntity) = Unit
        override suspend fun setDsiMark(id: String, mark: DsiMark, isFav: Boolean) = Unit
        override suspend fun updateTags(id: String, tagsCsv: String) = Unit
        override suspend fun updateSyncState(id: String, state: SyncState, error: String?) = Unit
        override suspend fun updateSha256(id: String, sha256: String) = Unit
        override suspend fun updateLocalThumbPath(id: String, path: String) = Unit
        override suspend fun updateLocalHdPreviewPath(id: String, path: String?) = Unit
        override suspend fun updatePreviewPaths(id: String, localThumbPath: String?, localHdPreviewPath: String?) = Unit
        override suspend fun updateTelegramThumbFileId(id: String, thumbFileId: String) = Unit
        override suspend fun updateCachedCloudPath(id: String, path: String?) = Unit
        override suspend fun getExpiredTrash(cutoffMillis: Long): List<MediaItemEntity> = emptyList()
    }
}
