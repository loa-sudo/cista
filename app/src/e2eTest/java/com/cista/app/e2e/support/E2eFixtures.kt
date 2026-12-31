package com.cista.app.e2e.support

import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchJobEntity
import com.cista.app.data.local.BatchSessionEntity
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.RichMediaMetadata
import com.cista.app.data.telegram.CloudIndexedChunk
import com.cista.app.data.telegram.CloudIndexedMedia
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/**
 * Named-argument fixture factories and deterministic binary/hash helpers for Cista v1.2.0 E2E tests.
 */
object E2eFixtures {

    fun epochMillis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 12,
        minute: Int = 0,
        second: Int = 0,
        zoneId: ZoneId = ZoneOffset.UTC
    ): Long = LocalDateTime.of(year, month, day, hour, minute, second)
        .atZone(zoneId)
        .toInstant()
        .toEpochMilli()

    fun mediaItem(
        id: String,
        fileName: String = "$id.jpg",
        mimeType: String = if (fileName.endsWith(".mp4", ignoreCase = true)) "video/mp4" else "image/jpeg",
        mediaType: MediaType = if (mimeType.startsWith("video/")) MediaType.VIDEO else MediaType.PHOTO,
        sizeBytes: Long = if (mediaType == MediaType.VIDEO) 12L * 1024L * 1024L else 3L * 1024L * 1024L,
        dateTaken: Long = epochMillis(2025, 8, 26, 12, 0, 0),
        dateAdded: Long = dateTaken + 1_000L,
        localUri: String? = "content://media/external/images/media/$id",
        mediaStoreId: Long? = id.hashCode().toLong().let { if (it < 0) -it else it }.coerceAtLeast(1L),
        width: Int = if (mediaType == MediaType.VIDEO) 3840 else 4032,
        height: Int = if (mediaType == MediaType.VIDEO) 2160 else 3024,
        durationMs: Long = if (mediaType == MediaType.VIDEO) 45_000L else 0L,
        bucketName: String = "Cámara",
        sha256: String? = null,
        syncState: SyncState = SyncState.LOCAL_ONLY,
        telegramMessageId: Long? = null,
        telegramFileId: String? = null,
        telegramThumbFileId: String? = null,
        telegramTopicId: Int? = null,
        isChunked: Boolean = false,
        chunkCount: Int = 1,
        localThumbPath: String? = null,
        localHdPreviewPath: String? = null,
        cachedCloudPath: String? = null,
        isFavorite: Boolean = false,
        dsiMark: DsiMark = DsiMark.NONE,
        dominantColor: String? = null,
        aiLabelsCsv: String = "",
        analyzedAt: Long? = null,
        isTrashed: Boolean = false,
        trashedAt: Long? = null,
        tagsCsv: String = "",
        metadataJson: String? = null,
        lastError: String? = null,
        verifiedAt: Long? = null
    ): MediaItemEntity = MediaItemEntity(
        id = id,
        localUri = localUri,
        mediaStoreId = mediaStoreId,
        fileName = fileName,
        mimeType = mimeType,
        mediaType = mediaType,
        sizeBytes = sizeBytes,
        width = width,
        height = height,
        durationMs = durationMs,
        dateTaken = dateTaken,
        dateAdded = dateAdded,
        bucketName = bucketName,
        sha256 = sha256,
        syncState = syncState,
        telegramMessageId = telegramMessageId,
        telegramFileId = telegramFileId,
        telegramThumbFileId = telegramThumbFileId,
        telegramTopicId = telegramTopicId,
        isChunked = isChunked,
        chunkCount = chunkCount,
        localThumbPath = localThumbPath,
        localHdPreviewPath = localHdPreviewPath,
        cachedCloudPath = cachedCloudPath,
        isFavorite = isFavorite,
        dsiMark = dsiMark,
        dominantColor = dominantColor,
        aiLabelsCsv = aiLabelsCsv,
        analyzedAt = analyzedAt,
        isTrashed = isTrashed,
        trashedAt = trashedAt,
        tagsCsv = tagsCsv,
        metadataJson = metadataJson,
        lastError = lastError,
        verifiedAt = verifiedAt
    )

    fun batchSession(
        id: String = "session-1",
        title: String = "Vacaciones 2025",
        direction: BatchDirection = BatchDirection.UPLOAD,
        status: BatchSessionStatus = BatchSessionStatus.RUNNING,
        totalBatches: Int = 6,
        completedBatches: Int = 0,
        totalItems: Int = 541,
        completedItems: Int = 0,
        failedItems: Int = 0,
        totalBytes: Long = 1_500_000_000L,
        transferredBytes: Long = 0L,
        wifiOnly: Boolean = true,
        chargingOnly: Boolean = false,
        createdAt: Long = epochMillis(2025, 8, 26, 20, 0),
        updatedAt: Long = createdAt
    ): BatchSessionEntity = BatchSessionEntity(
        id = id,
        title = title,
        direction = direction,
        status = status,
        totalBatches = totalBatches,
        completedBatches = completedBatches,
        totalItems = totalItems,
        completedItems = completedItems,
        failedItems = failedItems,
        totalBytes = totalBytes,
        transferredBytes = transferredBytes,
        wifiOnly = wifiOnly,
        chargingOnly = chargingOnly,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun batchJob(
        id: String = "job-1",
        title: String = "Vacaciones 2025 (Lote 1/6)",
        direction: BatchDirection = BatchDirection.UPLOAD,
        status: BatchStatus = BatchStatus.RUNNING,
        sortOrder: BatchSortOrder = BatchSortOrder.NEWEST_FIRST,
        wifiOnly: Boolean = true,
        chargingOnly: Boolean = false,
        maxFiles: Int = 100,
        maxTotalBytes: Long = 1024L * 1024L * 1024L,
        totalItems: Int = 100,
        completedItems: Int = 0,
        failedItems: Int = 0,
        totalBytes: Long = 250L * 1024L * 1024L,
        transferredBytes: Long = 0L,
        sessionId: String? = null,
        batchIndex: Int = 1,
        totalBatchesInSession: Int = 1,
        createdAt: Long = epochMillis(2025, 8, 26, 20, 0),
        updatedAt: Long = createdAt
    ): BatchJobEntity = BatchJobEntity(
        id = id,
        title = title,
        direction = direction,
        status = status,
        sortOrder = sortOrder,
        wifiOnly = wifiOnly,
        maxFiles = maxFiles,
        maxTotalBytes = maxTotalBytes,
        totalItems = totalItems,
        completedItems = completedItems,
        failedItems = failedItems,
        totalBytes = totalBytes,
        transferredBytes = transferredBytes,
        sessionId = sessionId,
        batchIndex = batchIndex,
        totalBatchesInSession = totalBatchesInSession,
        chargingOnly = chargingOnly,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun cloudIndexedMedia(
        id: String,
        fileName: String = "$id.jpg",
        mimeType: String = if (fileName.endsWith(".mp4")) "video/mp4" else "image/jpeg",
        mediaType: String = if (mimeType.startsWith("video/")) MediaType.VIDEO.name else MediaType.PHOTO.name,
        sizeBytes: Long = 4L * 1024L * 1024L,
        dateTaken: Long = epochMillis(2025, 8, 26, 15, 30),
        dateAdded: Long = dateTaken + 2_000L,
        bucketName: String = "Vacaciones 2025",
        sha256: String? = "a".repeat(64),
        telegramMessageId: Long? = 1001L,
        telegramFileId: String? = "AgACAgIAAxkBA_$id",
        telegramThumbFileId: String? = "AAMCAgADGQE_$id",
        telegramTopicId: Int? = null,
        isChunked: Boolean = false,
        chunkCount: Int = 1,
        chunks: List<CloudIndexedChunk> = emptyList(),
        isFavorite: Boolean = false,
        dsiMark: String = DsiMark.NONE.name,
        dominantColor: String? = DominantColorBucket.BLUE.name,
        aiLabelsCsv: String = "playa,mar,beach",
        isTrashed: Boolean = false,
        trashedAt: Long? = null,
        tagsCsv: String = "verano",
        metadataJson: String? = """{"cameraMake":"Google","cameraModel":"Pixel 8 Pro"}""",
        verifiedAt: Long? = dateAdded + 5_000L
    ): CloudIndexedMedia = CloudIndexedMedia(
        id = id,
        fileName = fileName,
        mimeType = mimeType,
        mediaType = mediaType,
        sizeBytes = sizeBytes,
        dateTaken = dateTaken,
        dateAdded = dateAdded,
        bucketName = bucketName,
        sha256 = sha256,
        telegramMessageId = telegramMessageId,
        telegramFileId = telegramFileId,
        telegramThumbFileId = telegramThumbFileId,
        telegramTopicId = telegramTopicId,
        isChunked = isChunked,
        chunkCount = chunkCount,
        chunks = chunks,
        isFavorite = isFavorite,
        dsiMark = dsiMark,
        dominantColor = dominantColor,
        aiLabelsCsv = aiLabelsCsv,
        isTrashed = isTrashed,
        trashedAt = trashedAt,
        tagsCsv = tagsCsv,
        metadataJson = metadataJson,
        verifiedAt = verifiedAt
    )

    fun richMetadata(
        fileName: String = "IMG_20250826_153000.jpg",
        mimeType: String = "image/jpeg",
        mediaType: String = MediaType.PHOTO.name,
        sizeBytes: Long = 4_200_000L,
        width: Int = 4032,
        height: Int = 3024,
        dateTaken: Long = epochMillis(2025, 8, 26, 15, 30),
        dateAdded: Long = epochMillis(2025, 8, 26, 18, 0),
        cameraMake: String? = "Google",
        cameraModel: String? = "Pixel 8 Pro",
        lensModel: String? = "Pixel 8 Pro back camera 6.9mm f/1.68",
        apertureRaw: String? = "1.68",
        shutterRaw: String? = "0.001",
        iso: String? = "100",
        focalLengthRaw: String? = "6900/1000",
        flashRaw: Int? = 0,
        latitude: Double? = 10.48059,
        longitude: Double? = -66.90360,
        durationMs: Long = 0L,
        frameRate: Double? = null,
        bitrateBps: Long? = null,
        videoCodec: String? = null
    ): RichMediaMetadata = RichMediaMetadata(
        fileName = fileName,
        mimeType = mimeType,
        mediaType = mediaType,
        sizeBytes = sizeBytes,
        width = width,
        height = height,
        dateTaken = dateTaken,
        dateAdded = dateAdded,
        cameraMake = cameraMake,
        cameraModel = cameraModel,
        lensModel = lensModel,
        apertureRaw = apertureRaw,
        shutterRaw = shutterRaw,
        iso = iso,
        focalLengthRaw = focalLengthRaw,
        flashRaw = flashRaw,
        latitude = latitude,
        longitude = longitude,
        durationMs = durationMs,
        frameRate = frameRate,
        bitrateBps = bitrateBps,
        videoCodec = videoCodec
    )

    /**
     * Generates a realistic multi-day vacation album containing [photoCount] photos plus an optional
     * >20 MiB 4K video ready for full-album multi-batch, streaming chunking, and DSi Modo Mesa journeys.
     */
    fun vacationAlbumDataset(
        photoCount: Int = 540,
        include4kVideo: Boolean = true,
        bucketName: String = "Vacaciones 2025",
        zoneId: ZoneId = ZoneOffset.UTC
    ): List<MediaItemEntity> {
        val items = ArrayList<MediaItemEntity>(photoCount + if (include4kVideo) 1 else 0)
        val marks = listOf(DsiMark.NONE, DsiMark.NONE, DsiMark.HEART, DsiMark.CLOVER, DsiMark.STAR)
        val colors = listOf(
            DominantColorBucket.BLUE.name,
            DominantColorBucket.ORANGE.name,
            DominantColorBucket.GREEN.name,
            DominantColorBucket.YELLOW.name
        )
        for (i in 0 until photoCount) {
            val dayOffset = i / 45 // 12 distinct days for 540 photos
            val minuteOfDay = (i % 45) * 20
            val ts = epochMillis(
                year = 2025,
                month = 8,
                day = 15 + dayOffset,
                hour = 8 + (minuteOfDay / 60),
                minute = minuteOfDay % 60,
                second = 0,
                zoneId = zoneId
            )
            val mark = marks[i % marks.size]
            items.add(
                mediaItem(
                    id = "vac-photo-${i.toString().padStart(4, '0')}",
                    fileName = "VAC_202508${(15 + dayOffset).toString().padStart(2, '0')}_${i.toString().padStart(4, '0')}.jpg",
                    mimeType = "image/jpeg",
                    mediaType = MediaType.PHOTO,
                    sizeBytes = (1_800_000L + (i % 7) * 350_000L), // ~1.8–3.9 MB each
                    dateTaken = ts,
                    dateAdded = ts + 1_500L,
                    bucketName = bucketName,
                    syncState = SyncState.LOCAL_ONLY,
                    dsiMark = mark,
                    isFavorite = mark == DsiMark.HEART,
                    dominantColor = colors[i % colors.size],
                    aiLabelsCsv = if (i % 2 == 0) "playa,mar,beach" else "atardecer,paisaje,sunset",
                    metadataJson = """{"cameraMake":"Sony","cameraModel":"A7 IV"}"""
                )
            )
        }
        if (include4kVideo) {
            val vidTs = epochMillis(2025, 8, 26, 18, 45, 0, zoneId)
            items.add(
                mediaItem(
                    id = "vac-video-4k-0001",
                    fileName = "VAC_20250826_SUNSET_4K.mp4",
                    mimeType = "video/mp4",
                    mediaType = MediaType.VIDEO,
                    sizeBytes = 42L * 1024L * 1024L, // 42 MiB -> 3 x 19 MiB parts
                    dateTaken = vidTs,
                    dateAdded = vidTs + 2_000L,
                    width = 3840,
                    height = 2160,
                    durationMs = 92_000L,
                    bucketName = bucketName,
                    syncState = SyncState.LOCAL_ONLY,
                    dsiMark = DsiMark.STAR,
                    dominantColor = DominantColorBucket.ORANGE.name,
                    aiLabelsCsv = "atardecer,video,sunset",
                    metadataJson = """{"videoCodec":"H.265","frameRate":60.0}"""
                )
            )
        }
        return items
    }

    fun deterministicBytes(size: Int, seed: Long = 0xC157A120L): ByteArray {
        val bytes = ByteArray(size)
        var state = seed
        for (i in 0 until size) {
            state = state * 6364136223846793005L + 1442695040888963407L
            bytes[i] = ((state ushr 24) and 0xFFL).toByte()
        }
        return bytes
    }

    /**
     * Deterministic non-materialized byte stream for large (>20 MiB) streaming tests without
     * retaining a second full payload copy in heap.
     */
    fun deterministicInputStream(totalSizeBytes: Long, seed: Long = 0xC157A120L): InputStream {
        return object : InputStream() {
            private var remaining = totalSizeBytes
            private var state = seed

            override fun read(): Int {
                if (remaining <= 0L) return -1
                remaining--
                state = state * 6364136223846793005L + 1442695040888963407L
                return ((state ushr 24) and 0xFFL).toInt()
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (remaining <= 0L) return -1
                val count = minOf(len.toLong(), remaining).toInt()
                var s = state
                for (i in 0 until count) {
                    s = s * 6364136223846793005L + 1442695040888963407L
                    b[off + i] = ((s ushr 24) and 0xFFL).toByte()
                }
                state = s
                remaining -= count
                return count
            }
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        input.use { stream ->
            while (true) {
                val read = stream.read(buf)
                if (read == -1) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Normalizes JDK Spanish short-month formatting differences (e.g. "26 AGO." -> "26 AGO").
     */
    fun normalizeSpanishDayMonth(label: String): String {
        return label.trim()
            .uppercase(Locale.ROOT)
            .replace(".", "")
            .replace(Regex("\\s+"), " ")
    }
}
