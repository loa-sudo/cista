package com.cista.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

const val SQLITE_IN_CHUNK_SIZE = 500

class CistaTypeConverters {
    @TypeConverter fun fromMediaType(v: MediaType): String = v.name
    @TypeConverter fun toMediaType(v: String): MediaType = MediaType.valueOf(v)

    @TypeConverter fun fromSyncState(v: SyncState): String = v.name
    @TypeConverter fun toSyncState(v: String): SyncState = SyncState.valueOf(v)

    @TypeConverter fun fromDsiMark(v: DsiMark): String = v.name
    @TypeConverter fun toDsiMark(v: String): DsiMark = runCatching { DsiMark.valueOf(v) }.getOrDefault(DsiMark.NONE)

    @TypeConverter fun fromBatchDirection(v: BatchDirection): String = v.name
    @TypeConverter fun toBatchDirection(v: String): BatchDirection = BatchDirection.valueOf(v)

    @TypeConverter fun fromBatchSortOrder(v: BatchSortOrder): String = v.name
    @TypeConverter fun toBatchSortOrder(v: String): BatchSortOrder = BatchSortOrder.valueOf(v)

    @TypeConverter fun fromBatchStatus(v: BatchStatus): String = v.name
    @TypeConverter fun toBatchStatus(v: String): BatchStatus = BatchStatus.valueOf(v)

    @TypeConverter fun fromBatchSessionStatus(v: BatchSessionStatus): String = v.name
    @TypeConverter fun toBatchSessionStatus(v: String): BatchSessionStatus =
        runCatching { BatchSessionStatus.valueOf(v) }.getOrDefault(BatchSessionStatus.PAUSED)
}

data class DeviceAlbumSummary(
    val bucketName: String,
    val itemCount: Int,
    val backedUpCount: Int,
    val totalBytes: Long,
    val coverMediaId: String
)

data class VirtualAlbumSummary(
    val albumId: String,
    val name: String,
    val createdAt: Long,
    val itemCount: Int,
    val backedUpCount: Int,
    val totalBytes: Long,
    val coverMediaId: String?
)

data class VisualAnalysisUpdate(
    val id: String,
    val color: String?,
    val labelsCsv: String,
    val analyzedAt: Long
)

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_items WHERE isTrashed = 0 ORDER BY dateTaken DESC")
    fun observeActiveMedia(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isTrashed = 1 ORDER BY trashedAt DESC")
    fun observeTrashedMedia(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<MediaItemEntity?>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE localUri = :localUri LIMIT 1")
    suspend fun getByLocalUri(localUri: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE sha256 = :sha256 AND (syncState = 'BACKED_UP' OR syncState = 'CLOUD_ONLY') LIMIT 1")
    suspend fun findBackedUpByHash(sha256: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE isTrashed = 0")
    suspend fun getAllActive(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE syncState IN ('BACKED_UP', 'CLOUD_ONLY')")
    suspend fun getAllBackedUp(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE isTrashed = 0 AND analyzedAt IS NULL")
    suspend fun getUnanalyzedMedia(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE syncState = 'BACKED_UP' AND localUri IS NOT NULL AND verifiedAt IS NOT NULL AND isTrashed = 0")
    fun observeFreeableLocalMedia(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE syncState = 'BACKED_UP' AND localUri IS NOT NULL AND verifiedAt IS NOT NULL AND isTrashed = 0")
    suspend fun getFreeableLocalMedia(): List<MediaItemEntity>

    @Query(
        """
        SELECT bucketName,
               COUNT(*) as itemCount,
               SUM(CASE WHEN syncState IN ('BACKED_UP', 'CLOUD_ONLY') THEN 1 ELSE 0 END) as backedUpCount,
               SUM(sizeBytes) as totalBytes,
               (SELECT m2.id FROM media_items m2 WHERE m2.bucketName = media_items.bucketName AND m2.isTrashed = 0 ORDER BY m2.dateTaken DESC LIMIT 1) as coverMediaId
        FROM media_items
        WHERE isTrashed = 0
        GROUP BY bucketName
        ORDER BY itemCount DESC
        """
    )
    fun observeDeviceAlbums(): Flow<List<DeviceAlbumSummary>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Update
    suspend fun update(item: MediaItemEntity)

    @Query("UPDATE media_items SET dsiMark = :mark, isFavorite = :isFav WHERE id = :id")
    suspend fun setDsiMark(id: String, mark: DsiMark, isFav: Boolean)

    @Query("UPDATE media_items SET dsiMark = :mark, isFavorite = :isFav WHERE id IN (:ids)")
    suspend fun setDsiMarkForIdsChunk(ids: List<String>, mark: DsiMark, isFav: Boolean)

    @Transaction
    suspend fun setDsiMarkForIds(ids: List<String>, mark: DsiMark, isFav: Boolean) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            setDsiMarkForIdsChunk(chunk, mark, isFav)
        }
    }

    @Transaction
    suspend fun setDsiMarkBatch(ids: List<String>, mark: DsiMark) {
        if (ids.isEmpty()) return
        val isFav = mark == DsiMark.HEART
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            setDsiMarkForIdsChunk(chunk, mark, isFav)
        }
    }

    @Query("UPDATE media_items SET dominantColor = :color, aiLabelsCsv = :labelsCsv, analyzedAt = :analyzedAt WHERE id = :id")
    suspend fun updateVisualAnalysis(id: String, color: String?, labelsCsv: String, analyzedAt: Long)

    @Transaction
    suspend fun updateVisualAnalysisBatch(updates: List<VisualAnalysisUpdate>) {
        if (updates.isEmpty()) return
        updates.forEach { update ->
            updateVisualAnalysis(
                id = update.id,
                color = update.color,
                labelsCsv = update.labelsCsv,
                analyzedAt = update.analyzedAt
            )
        }
    }

    @Query("UPDATE media_items SET isTrashed = 1, trashedAt = :trashedAt WHERE id IN (:ids)")
    suspend fun moveToTrashChunk(ids: List<String>, trashedAt: Long)

    @Transaction
    suspend fun moveToTrash(ids: List<String>, trashedAt: Long) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            moveToTrashChunk(chunk, trashedAt)
        }
    }

    @Query("UPDATE media_items SET isTrashed = 0, trashedAt = NULL WHERE id IN (:ids)")
    suspend fun restoreFromTrashChunk(ids: List<String>)

    @Transaction
    suspend fun restoreFromTrash(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            restoreFromTrashChunk(chunk)
        }
    }

    @Query("UPDATE media_items SET tagsCsv = :tagsCsv WHERE id = :id")
    suspend fun updateTags(id: String, tagsCsv: String)

    @Query("UPDATE media_items SET syncState = :state, lastError = :error WHERE id = :id")
    suspend fun updateSyncState(id: String, state: SyncState, error: String? = null)

    @Query("UPDATE media_items SET syncState = :state, lastError = :error WHERE id IN (:ids)")
    suspend fun updateSyncStateChunk(ids: List<String>, state: SyncState, error: String? = null)

    @Transaction
    suspend fun updateSyncStateBatch(ids: List<String>, state: SyncState, error: String? = null) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            updateSyncStateChunk(chunk, state, error)
        }
    }

    @Query("UPDATE media_items SET syncState = :newState, lastError = :error WHERE id IN (:ids) AND syncState = :expectedState")
    suspend fun updateSyncStateIfCurrentChunk(
        ids: List<String>,
        expectedState: SyncState,
        newState: SyncState,
        error: String? = null
    )

    @Transaction
    suspend fun updateSyncStateIfCurrentBatch(
        ids: List<String>,
        expectedState: SyncState,
        newState: SyncState,
        error: String? = null
    ) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            updateSyncStateIfCurrentChunk(chunk, expectedState, newState, error)
        }
    }

    @Query("UPDATE media_items SET sha256 = :sha256 WHERE id = :id")
    suspend fun updateSha256(id: String, sha256: String)

    @Query("UPDATE media_items SET localThumbPath = :path WHERE id = :id")
    suspend fun updateLocalThumbPath(id: String, path: String)

    @Query("UPDATE media_items SET localHdPreviewPath = :path WHERE id = :id")
    suspend fun updateLocalHdPreviewPath(id: String, path: String?)

    @Query("UPDATE media_items SET localThumbPath = :localThumbPath, localHdPreviewPath = :localHdPreviewPath WHERE id = :id")
    suspend fun updatePreviewPaths(id: String, localThumbPath: String?, localHdPreviewPath: String?)

    @Query("UPDATE media_items SET telegramThumbFileId = :thumbFileId WHERE id = :id")
    suspend fun updateTelegramThumbFileId(id: String, thumbFileId: String)

    @Query("UPDATE media_items SET cachedCloudPath = :path WHERE id = :id")
    suspend fun updateCachedCloudPath(id: String, path: String?)

    @Query("UPDATE media_items SET localUri = NULL, mediaStoreId = NULL, syncState = 'CLOUD_ONLY' WHERE id IN (:ids)")
    suspend fun markLocalFreedChunk(ids: List<String>)

    @Transaction
    suspend fun markLocalFreed(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            markLocalFreedChunk(chunk)
        }
    }

    @Transaction
    suspend fun markLocalFreedBatch(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            markLocalFreedChunk(chunk)
        }
    }

    @Query("DELETE FROM media_items WHERE id IN (:ids)")
    suspend fun deleteByIdsChunk(ids: List<String>)

    @Transaction
    suspend fun deleteByIds(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
            deleteByIdsChunk(chunk)
        }
    }

    @Query("SELECT * FROM media_items WHERE isTrashed = 1 AND trashedAt IS NOT NULL AND trashedAt < :cutoffMillis")
    suspend fun getExpiredTrash(cutoffMillis: Long): List<MediaItemEntity>
}

@Dao
interface ChunkDao {
    @Query("SELECT * FROM telegram_chunks WHERE mediaId = :mediaId ORDER BY partIndex ASC")
    suspend fun getChunksForMedia(mediaId: String): List<TelegramChunkEntity>

    @Query("SELECT * FROM telegram_chunks")
    suspend fun getAllChunks(): List<TelegramChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chunk: TelegramChunkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(chunks: List<TelegramChunkEntity>)

    @Query("DELETE FROM telegram_chunks WHERE mediaId = :mediaId")
    suspend fun deleteForMedia(mediaId: String)
}

@Dao
interface AlbumDao {
    @Query("SELECT * FROM virtual_albums ORDER BY createdAt DESC")
    fun observeAlbums(): Flow<List<VirtualAlbumEntity>>

    @Query(
        """
        SELECT va.id AS albumId,
               va.name AS name,
               va.createdAt AS createdAt,
               COUNT(m.id) AS itemCount,
               COALESCE(SUM(CASE WHEN m.syncState IN ('BACKED_UP', 'CLOUD_ONLY') THEN 1 ELSE 0 END), 0) AS backedUpCount,
               COALESCE(SUM(m.sizeBytes), 0) AS totalBytes,
               (
                   SELECT m2.id
                   FROM album_media_cross_ref ref2
                   INNER JOIN media_items m2 ON m2.id = ref2.mediaId
                   WHERE ref2.albumId = va.id AND m2.isTrashed = 0
                   ORDER BY m2.dateTaken DESC, m2.id DESC
                   LIMIT 1
               ) AS coverMediaId
        FROM virtual_albums va
        LEFT JOIN album_media_cross_ref ref ON ref.albumId = va.id
        LEFT JOIN media_items m ON m.id = ref.mediaId AND m.isTrashed = 0
        GROUP BY va.id, va.name, va.createdAt
        ORDER BY va.createdAt DESC
        """
    )
    fun observeVirtualAlbumSummaries(): Flow<List<VirtualAlbumSummary>>

    @Query("SELECT * FROM virtual_albums")
    suspend fun getAllAlbums(): List<VirtualAlbumEntity>

    @Query("SELECT * FROM virtual_albums WHERE id = :albumId LIMIT 1")
    suspend fun getAlbumById(albumId: String): VirtualAlbumEntity?

    @Query("SELECT * FROM album_media_cross_ref")
    fun observeAllLinks(): Flow<List<AlbumMediaCrossRef>>

    @Query("SELECT * FROM album_media_cross_ref")
    suspend fun getAllLinks(): List<AlbumMediaCrossRef>

    @Query("SELECT mediaId FROM album_media_cross_ref WHERE albumId = :albumId")
    suspend fun getMediaIdsForAlbum(albumId: String): List<String>

    @Query("SELECT mediaId FROM album_media_cross_ref WHERE albumId = :albumId")
    fun observeMediaIdsForAlbum(albumId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlbum(album: VirtualAlbumEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMediaToAlbum(links: List<AlbumMediaCrossRef>)

    @Query("DELETE FROM album_media_cross_ref WHERE albumId = :albumId AND mediaId = :mediaId")
    suspend fun removeMediaFromAlbum(albumId: String, mediaId: String)

    @Query("DELETE FROM virtual_albums WHERE id = :albumId")
    suspend fun deleteAlbum(albumId: String)

    @Query("DELETE FROM album_media_cross_ref WHERE albumId = :albumId")
    suspend fun deleteLinksForAlbum(albumId: String)
}

@Dao
interface BatchDao {
    @Query("SELECT * FROM batch_jobs ORDER BY createdAt DESC")
    fun observeJobs(): Flow<List<BatchJobEntity>>

    @Query("SELECT * FROM batch_jobs WHERE id = :jobId LIMIT 1")
    suspend fun getJob(jobId: String): BatchJobEntity?

    @Query("SELECT * FROM batch_jobs WHERE status IN ('RUNNING', 'PAUSED') ORDER BY updatedAt DESC LIMIT 1")
    fun observeActiveJob(): Flow<BatchJobEntity?>

    @Query("SELECT * FROM batch_jobs WHERE status = 'PAUSED' AND isAutoScheduled = 1 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestPausedAutoJob(): BatchJobEntity?

    @Query("SELECT * FROM batch_jobs WHERE status = 'RUNNING' ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestRunningJob(): BatchJobEntity?

    @Query("SELECT * FROM batch_jobs WHERE sessionId = :sessionId ORDER BY batchIndex ASC")
    suspend fun getJobsForSession(sessionId: String): List<BatchJobEntity>

    @Query("SELECT * FROM batch_jobs WHERE sessionId = :sessionId ORDER BY batchIndex ASC")
    fun observeJobsForSession(sessionId: String): Flow<List<BatchJobEntity>>

    @Query("SELECT * FROM batch_jobs WHERE sessionId = :sessionId AND status IN ('IDLE', 'RUNNING') ORDER BY batchIndex ASC LIMIT 1")
    suspend fun getNextRunnableJobForSession(sessionId: String): BatchJobEntity?

    @Query("SELECT * FROM batch_jobs WHERE status IN ('IDLE', 'RUNNING') ORDER BY createdAt ASC, batchIndex ASC LIMIT 1")
    suspend fun getNextQueuedJob(): BatchJobEntity?

    @Query("SELECT * FROM batch_job_items WHERE jobId = :jobId ORDER BY orderIndex ASC")
    suspend fun getItemsForJob(jobId: String): List<BatchJobItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(job: BatchJobEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJobs(jobs: List<BatchJobEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<BatchJobItemEntity>)

    @Query("UPDATE batch_jobs SET status = :status, statusMessage = :message, updatedAt = :updatedAt WHERE id = :jobId")
    suspend fun updateJobStatus(jobId: String, status: BatchStatus, message: String?, updatedAt: Long)

    @Query(
        """
        UPDATE batch_jobs
        SET status = :newStatus, statusMessage = :message, updatedAt = :updatedAt
        WHERE sessionId = :sessionId AND status IN (:fromStatuses)
        """
    )
    suspend fun updateJobsStatusForSession(
        sessionId: String,
        fromStatuses: List<BatchStatus>,
        newStatus: BatchStatus,
        message: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE batch_jobs
        SET completedItems = :completed, failedItems = :failed, transferredBytes = :transferredBytes,
            currentFileName = :currentFileName, currentFileProgress = :currentProgress,
            statusMessage = :statusMessage, updatedAt = :updatedAt
        WHERE id = :jobId
        """
    )
    suspend fun updateJobProgress(
        jobId: String,
        completed: Int,
        failed: Int,
        transferredBytes: Long,
        currentFileName: String?,
        currentProgress: Float,
        statusMessage: String?,
        updatedAt: Long
    )

    @Query("UPDATE batch_job_items SET state = :state, errorMessage = :error WHERE jobId = :jobId AND mediaId = :mediaId")
    suspend fun updateItemState(jobId: String, mediaId: String, state: String, error: String? = null)

    @Query("UPDATE batch_job_items SET state = 'PENDING', errorMessage = NULL WHERE jobId = :jobId AND state = 'FAILED'")
    suspend fun resetFailedItemsForJob(jobId: String)

    @Query(
        """
        SELECT i.*
        FROM batch_job_items i
        INNER JOIN batch_jobs j ON j.id = i.jobId
        WHERE j.sessionId = :sessionId AND i.state = 'FAILED'
        ORDER BY j.batchIndex ASC, i.orderIndex ASC
        """
    )
    suspend fun getFailedItemsForSession(sessionId: String): List<BatchJobItemEntity>

    @Query(
        """
        SELECT i.mediaId
        FROM batch_job_items i
        INNER JOIN batch_jobs j ON j.id = i.jobId
        WHERE j.sessionId = :sessionId AND i.state IN ('PENDING', 'RUNNING')
        """
    )
    suspend fun getPendingOrRunningMediaIdsForSession(sessionId: String): List<String>
}

@Dao
interface BatchSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: BatchSessionEntity)

    @Query("SELECT * FROM batch_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): BatchSessionEntity?

    @Query("SELECT * FROM batch_sessions WHERE id = :sessionId LIMIT 1")
    fun observeSession(sessionId: String): Flow<BatchSessionEntity?>

    @Query("SELECT * FROM batch_sessions WHERE status IN ('RUNNING', 'PAUSED') ORDER BY updatedAt DESC LIMIT 1")
    fun observeActiveSession(): Flow<BatchSessionEntity?>

    @Query("SELECT * FROM batch_sessions ORDER BY createdAt DESC")
    fun observeAllSessions(): Flow<List<BatchSessionEntity>>

    @Query("SELECT * FROM batch_sessions WHERE status = 'RUNNING' ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestRunningSession(): BatchSessionEntity?

    @Query("UPDATE batch_sessions SET status = :status, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateStatus(sessionId: String, status: BatchSessionStatus, updatedAt: Long)

    @Query(
        """
        UPDATE batch_sessions
        SET completedBatches = :completedBatches,
            completedItems = :completedItems,
            failedItems = :failedItems,
            transferredBytes = :transferredBytes,
            updatedAt = :updatedAt
        WHERE id = :sessionId
        """
    )
    suspend fun updateProgress(
        sessionId: String,
        completedBatches: Int,
        completedItems: Int,
        failedItems: Int,
        transferredBytes: Long,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE batch_sessions
        SET status = :status,
            completedBatches = :completedBatches,
            completedItems = :completedItems,
            failedItems = :failedItems,
            transferredBytes = :transferredBytes,
            updatedAt = :updatedAt
        WHERE id = :sessionId
        """
    )
    suspend fun updateStatusAndProgress(
        sessionId: String,
        status: BatchSessionStatus,
        completedBatches: Int,
        completedItems: Int,
        failedItems: Int,
        transferredBytes: Long,
        updatedAt: Long
    )

    @Query("DELETE FROM batch_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)
}
