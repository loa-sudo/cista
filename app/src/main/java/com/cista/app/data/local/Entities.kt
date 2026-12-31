package com.cista.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MediaType {
    PHOTO,
    VIDEO
}

enum class SyncState {
    LOCAL_ONLY,
    QUEUED,
    UPLOADING,
    BACKED_UP,
    CLOUD_ONLY,
    DOWNLOADING,
    FAILED
}

/**
 * Exclusive Nintendo DSi-style marks: each photo/video holds at most one mark.
 * Tapping another mark replaces the active one; tapping the same mark clears it to NONE.
 */
enum class DsiMark(val label: String, val emoji: String) {
    NONE("Sin marca", ""),
    HEART("Corazón", "❤️"),
    CLOVER("Trébol", "🍀"),
    STAR("Estrella", "⭐")
}

enum class DominantColorBucket(val label: String, val swatchHex: Long) {
    RED("Rojo", 0xFFD94A4A),
    ORANGE("Naranja", 0xFFE3833A),
    YELLOW("Amarillo", 0xFFE2BE3A),
    GREEN("Verde", 0xFF3E9B63),
    BLUE("Azul", 0xFF3B78C4),
    PURPLE("Morado", 0xFF8355C4),
    PINK("Rosa", 0xFFD9649A),
    WHITE("Claro", 0xFFF2EFE9),
    BLACK("Oscuro", 0xFF23201E),
    GRAY("Neutro", 0xFF8C8680)
}

enum class BatchDirection {
    UPLOAD,
    DOWNLOAD
}

enum class BatchSortOrder {
    NEWEST_FIRST,
    OLDEST_FIRST
}

enum class BatchStatus {
    IDLE,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class BatchSessionStatus {
    RUNNING,
    PAUSED,
    COMPLETED,
    PARTIAL_FAILED,
    CANCELLED
}

@Entity(
    tableName = "media_items",
    indices = [
        Index(value = ["sha256"]),
        Index(value = ["localUri"]),
        Index(value = ["syncState"]),
        Index(value = ["bucketName"]),
        Index(value = ["dateTaken"]),
        Index(value = ["isTrashed"]),
        Index(value = ["dsiMark"]),
        Index(value = ["dominantColor"]),
        Index(value = ["isTrashed", "dateTaken"], name = "index_media_items_isTrashed_dateTaken"),
        Index(
            value = ["isTrashed", "bucketName", "dateTaken"],
            name = "index_media_items_isTrashed_bucketName_dateTaken"
        )
    ]
)
data class MediaItemEntity(
    @PrimaryKey
    val id: String,
    val localUri: String? = null,
    val mediaStoreId: Long? = null,
    val fileName: String,
    val mimeType: String,
    val mediaType: MediaType,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val dateTaken: Long,
    val dateAdded: Long,
    val bucketName: String = "Cámara",
    val sha256: String? = null,
    val syncState: SyncState = SyncState.LOCAL_ONLY,
    val telegramMessageId: Long? = null,
    val telegramFileId: String? = null,
    val telegramThumbFileId: String? = null,
    val telegramTopicId: Int? = null,
    val isChunked: Boolean = false,
    val chunkCount: Int = 1,
    val localThumbPath: String? = null,
    val cachedCloudPath: String? = null,
    val isFavorite: Boolean = false,
    val dsiMark: DsiMark = DsiMark.NONE,
    val dominantColor: String? = null,
    val aiLabelsCsv: String = "",
    val analyzedAt: Long? = null,
    val isTrashed: Boolean = false,
    val trashedAt: Long? = null,
    val tagsCsv: String = "",
    val metadataJson: String? = null,
    val lastError: String? = null,
    val verifiedAt: Long? = null,
    val localHdPreviewPath: String? = null
) {
    val hasLocalCopy: Boolean
        get() = !localUri.isNullOrBlank()

    val isInCloud: Boolean
        get() = syncState == SyncState.BACKED_UP ||
            syncState == SyncState.CLOUD_ONLY ||
            syncState == SyncState.DOWNLOADING ||
            (telegramMessageId != null && (telegramFileId != null || isChunked))

    val effectiveMark: DsiMark
        get() = if (dsiMark != DsiMark.NONE) dsiMark else if (isFavorite) DsiMark.HEART else DsiMark.NONE

    val formatExtension: String
        get() = fileName.substringAfterLast('.', "")
            .uppercase()
            .ifBlank { mimeType.substringAfter('/').uppercase() }

    val tagsList: List<String>
        get() = tagsCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    val aiLabelsList: List<String>
        get() = aiLabelsCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}

@Entity(
    tableName = "telegram_chunks",
    primaryKeys = ["mediaId", "partIndex"],
    indices = [Index(value = ["mediaId"])]
)
data class TelegramChunkEntity(
    val mediaId: String,
    val partIndex: Int,
    val totalParts: Int,
    val fileId: String,
    val messageId: Long,
    val sizeBytes: Long,
    val partSha256: String
)

@Entity(tableName = "virtual_albums")
data class VirtualAlbumEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val createdAt: Long
)

@Entity(
    tableName = "album_media_cross_ref",
    primaryKeys = ["albumId", "mediaId"],
    indices = [Index(value = ["mediaId"])]
)
data class AlbumMediaCrossRef(
    val albumId: String,
    val mediaId: String
)

@Entity(
    tableName = "batch_sessions",
    indices = [
        Index(value = ["status", "updatedAt"], name = "index_batch_sessions_status_updatedAt")
    ]
)
data class BatchSessionEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val direction: BatchDirection,
    val status: BatchSessionStatus,
    val totalBatches: Int,
    val completedBatches: Int = 0,
    val totalItems: Int,
    val completedItems: Int = 0,
    val failedItems: Int = 0,
    val totalBytes: Long,
    val transferredBytes: Long = 0L,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "batch_jobs",
    indices = [
        Index(value = ["sessionId", "batchIndex"], name = "index_batch_jobs_sessionId_batchIndex")
    ]
)
data class BatchJobEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val direction: BatchDirection,
    val status: BatchStatus,
    val sortOrder: BatchSortOrder,
    val wifiOnly: Boolean,
    val maxFiles: Int,
    val maxTotalBytes: Long,
    val totalItems: Int,
    val completedItems: Int = 0,
    val failedItems: Int = 0,
    val totalBytes: Long,
    val transferredBytes: Long = 0L,
    val currentFileName: String? = null,
    val currentFileProgress: Float = 0f,
    val statusMessage: String? = null,
    val isAutoScheduled: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val sessionId: String? = null,
    @ColumnInfo(defaultValue = "1")
    val batchIndex: Int = 1,
    @ColumnInfo(defaultValue = "1")
    val totalBatchesInSession: Int = 1,
    @ColumnInfo(defaultValue = "0")
    val chargingOnly: Boolean = false
)

@Entity(
    tableName = "batch_job_items",
    primaryKeys = ["jobId", "mediaId"],
    indices = [Index(value = ["jobId", "orderIndex"])]
)
data class BatchJobItemEntity(
    val jobId: String,
    val mediaId: String,
    val orderIndex: Int,
    val state: String = "PENDING", // PENDING, RUNNING, DONE, FAILED, SKIPPED
    val errorMessage: String? = null
)
