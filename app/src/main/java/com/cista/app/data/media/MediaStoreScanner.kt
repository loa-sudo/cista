package com.cista.app.data.media

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.cista.app.data.local.MediaDao
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MediaStoreScanner(
    private val context: Context,
    private val mediaDao: MediaDao
) {

    /**
     * Scans device photos and videos from Android MediaStore and reconciles them with Room DB:
     * - New local files are inserted as LOCAL_ONLY
     * - Existing backed-up items keep their Telegram metadata & syncState
     * - Items deleted externally from the device become CLOUD_ONLY (if backed up) or are removed if local-only
     */
    suspend fun syncDeviceGallery(): Int = withContext(Dispatchers.IO) {
        val deviceItems = mutableListOf<ScannedLocalMedia>()
        deviceItems += queryMediaStore(isVideo = false)
        deviceItems += queryMediaStore(isVideo = true)

        val existingAll = mediaDao.getAllActive()
        val existingByUri = existingAll.filter { it.localUri != null }.associateBy { it.localUri!! }
        val seenUris = mutableSetOf<String>()
        val toUpsert = mutableListOf<MediaItemEntity>()

        for (local in deviceItems) {
            seenUris.add(local.uriString)
            val existing = existingByUri[local.uriString]
            if (existing != null) {
                if (existing.sizeBytes != local.sizeBytes ||
                    existing.fileName != local.fileName ||
                    existing.bucketName != local.bucketName
                ) {
                    toUpsert.add(
                        existing.copy(
                            fileName = local.fileName,
                            sizeBytes = local.sizeBytes,
                            width = local.width.takeIf { it > 0 } ?: existing.width,
                            height = local.height.takeIf { it > 0 } ?: existing.height,
                            durationMs = local.durationMs.takeIf { it > 0L } ?: existing.durationMs,
                            bucketName = local.bucketName
                        )
                    )
                }
            } else {
                toUpsert.add(
                    MediaItemEntity(
                        id = UUID.randomUUID().toString(),
                        localUri = local.uriString,
                        mediaStoreId = local.mediaStoreId,
                        fileName = local.fileName,
                        mimeType = local.mimeType,
                        mediaType = local.mediaType,
                        sizeBytes = local.sizeBytes,
                        width = local.width,
                        height = local.height,
                        durationMs = local.durationMs,
                        dateTaken = local.dateTaken,
                        dateAdded = local.dateAdded,
                        bucketName = local.bucketName,
                        syncState = SyncState.LOCAL_ONLY
                    )
                )
            }
        }

        if (toUpsert.isNotEmpty()) {
            mediaDao.upsertAll(toUpsert)
        }

        // Handle files that disappeared from the device storage
        val missingLocalOnlyIds = mutableListOf<String>()
        val missingBackedUpIds = mutableListOf<String>()
        for (existing in existingAll) {
            val uri = existing.localUri ?: continue
            if (uri !in seenUris) {
                if (existing.isInCloud) {
                    missingBackedUpIds.add(existing.id)
                } else {
                    missingLocalOnlyIds.add(existing.id)
                }
            }
        }
        if (missingBackedUpIds.isNotEmpty()) {
            mediaDao.markLocalFreed(missingBackedUpIds)
        }
        if (missingLocalOnlyIds.isNotEmpty()) {
            mediaDao.deleteByIds(missingLocalOnlyIds)
        }

        deviceItems.size
    }

    /**
     * Saves a downloaded cloud file back into the user's device gallery (Pictures/Cista or Movies/Cista)
     * preserving original filename and MIME type.
     */
    suspend fun saveFileToDeviceGallery(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        mediaType: MediaType
    ): Uri? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collection = if (mediaType == MediaType.VIDEO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val baseDir = if (mediaType == MediaType.VIDEO) {
                    Environment.DIRECTORY_MOVIES
                } else {
                    Environment.DIRECTORY_PICTURES
                }
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/Cista")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(collection, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    /**
     * On Android 11+ (API 30+), creates an OS-verified MediaStore delete confirmation PendingIntent
     * for safely freeing local copies of verified Telegram backups.
     */
    fun createNativeDeleteIntent(items: List<MediaItemEntity>): PendingIntent? {
        val uris = items.mapNotNull { it.localUri?.let(Uri::parse) }
        if (uris.isEmpty()) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createDeleteRequest(context.contentResolver, uris)
        } else {
            null
        }
    }

    /**
     * Legacy fallback for Android 8.0–10 (API 26–29) where createDeleteRequest does not exist.
     */
    suspend fun deleteLocalLegacy(items: List<MediaItemEntity>): List<String> = withContext(Dispatchers.IO) {
        val deletedIds = mutableListOf<String>()
        for (item in items) {
            val uri = item.localUri?.let(Uri::parse) ?: continue
            val rows = runCatching { context.contentResolver.delete(uri, null, null) }.getOrDefault(0)
            if (rows > 0) {
                deletedIds.add(item.id)
            }
        }
        deletedIds
    }

    private fun queryMediaStore(isVideo: Boolean): List<ScannedLocalMedia> {
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            if (isVideo) {
                add(MediaStore.Video.VideoColumns.DURATION)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        val results = mutableListOf<ScannedLocalMedia>()

        runCatching {
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val addedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val takenCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                val bucketCol = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                val durationCol = if (isVideo) cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (size <= 0L) continue
                    val name = (if (nameCol >= 0) cursor.getString(nameCol) else null)
                        ?: if (isVideo) "video_$id.mp4" else "foto_$id.jpg"
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null)
                        ?: if (isVideo) "video/mp4" else "image/jpeg"
                    val width = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                    val dateAddedSec = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
                    val dateAddedMs = dateAddedSec * 1000L
                    val dateTakenMs = (if (takenCol >= 0) cursor.getLong(takenCol) else 0L)
                        .takeIf { it > 0L } ?: dateAddedMs
                    val bucket = (if (bucketCol >= 0) cursor.getString(bucketCol) else null)
                        ?.takeIf { it.isNotBlank() } ?: "Cámara"
                    val duration = if (durationCol >= 0) cursor.getLong(durationCol) else 0L

                    val uri = ContentUris.withAppendedId(collection, id)
                    results.add(
                        ScannedLocalMedia(
                            mediaStoreId = id,
                            uriString = uri.toString(),
                            fileName = name,
                            mimeType = mime,
                            mediaType = if (isVideo) MediaType.VIDEO else MediaType.PHOTO,
                            sizeBytes = size,
                            width = width,
                            height = height,
                            durationMs = duration,
                            dateTaken = dateTakenMs,
                            dateAdded = dateAddedMs,
                            bucketName = bucket
                        )
                    )
                }
            }
        }
        return results
    }
}

private data class ScannedLocalMedia(
    val mediaStoreId: Long,
    val uriString: String,
    val fileName: String,
    val mimeType: String,
    val mediaType: MediaType,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val dateTaken: Long,
    val dateAdded: Long,
    val bucketName: String
)
