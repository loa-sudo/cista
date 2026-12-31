package com.cista.app.data.media

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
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

sealed class LegacyDeleteResult {
    data class Deleted(val deletedIds: List<String>) : LegacyDeleteResult()
    data class RequiresUserConsent(
        val deletedIds: List<String>,
        val intentSender: IntentSender,
        val pendingItem: MediaItemEntity
    ) : LegacyDeleteResult()
}

class MediaStoreScanner(
    private val context: Context,
    private val mediaDao: MediaDao
) {

    /**
     * Scans device photos and videos from Android MediaStore and reconciles them with Room DB.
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

        // Handle files that disappeared from the device storage (chunked bulk DAOs handle >999 IDs)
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
            mediaDao.markLocalFreedBatch(missingBackedUpIds)
        }
        if (missingLocalOnlyIds.isNotEmpty()) {
            mediaDao.deleteByIds(missingLocalOnlyIds)
        }

        deviceItems.size
    }

    /**
     * Saves a downloaded cloud file back into the user's device gallery preserving original
     * filename, MIME type, DATE_TAKEN, and subfolder (Pictures/Cista/<bucket> or Movies/Cista/<bucket>).
     */
    suspend fun saveFileToDeviceGallery(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        mediaType: MediaType,
        dateTakenMillis: Long = System.currentTimeMillis(),
        bucketName: String? = null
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

        val safeSubfolder = bucketName
            ?.trim()
            ?.replace(Regex("[^a-zA-Z0-9 _-]"), "")
            ?.takeIf { it.isNotBlank() && !it.equals("Cista", ignoreCase = true) }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (dateTakenMillis > 0L) {
                put(MediaStore.MediaColumns.DATE_TAKEN, dateTakenMillis)
                put(MediaStore.MediaColumns.DATE_MODIFIED, dateTakenMillis / 1000L)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val baseDir = if (mediaType == MediaType.VIDEO) {
                    Environment.DIRECTORY_MOVIES
                } else {
                    Environment.DIRECTORY_PICTURES
                }
                val relPath = if (safeSubfolder != null) "$baseDir/Cista/$safeSubfolder" else "$baseDir/Cista"
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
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
     * On Android 11+ (API 30+), creates chunked OS-verified MediaStore delete confirmation
     * PendingIntents (<= 250 URIs each to avoid TransactionTooLargeException on huge galleries).
     */
    fun createNativeDeleteIntents(items: List<MediaItemEntity>): List<Pair<PendingIntent, List<MediaItemEntity>>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val withUri = items.filter { !it.localUri.isNullOrBlank() }
        if (withUri.isEmpty()) return emptyList()
        return withUri.chunked(DELETE_REQUEST_CHUNK_SIZE).mapNotNull { chunk ->
            val uris = chunk.mapNotNull { it.localUri?.let(Uri::parse) }
            if (uris.isEmpty()) null
            else MediaStore.createDeleteRequest(context.contentResolver, uris) to chunk
        }
    }

    fun createNativeDeleteIntent(items: List<MediaItemEntity>): PendingIntent? {
        return createNativeDeleteIntents(items).firstOrNull()?.first
    }

    /**
     * Handles Android 8–10 (API 26–29) local MediaStore deletion, surfacing API 29
     * RecoverableSecurityException IntentSender cleanly so the UI can ask the user for consent.
     */
    suspend fun deleteLocalSingleOrLegacy(items: List<MediaItemEntity>): LegacyDeleteResult =
        withContext(Dispatchers.IO) {
            val deletedIds = mutableListOf<String>()
            for (item in items) {
                val uri = item.localUri?.let(Uri::parse) ?: continue
                try {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0) {
                        deletedIds.add(item.id)
                    }
                } catch (ex: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && ex is RecoverableSecurityException) {
                        return@withContext LegacyDeleteResult.RequiresUserConsent(
                            deletedIds = deletedIds,
                            intentSender = ex.userAction.actionIntent.intentSender,
                            pendingItem = item
                        )
                    }
                } catch (_: Throwable) {
                    // Skip unreadable/stale URI safely
                }
            }
            LegacyDeleteResult.Deleted(deletedIds)
        }

    suspend fun deleteLocalLegacy(items: List<MediaItemEntity>): List<String> {
        return when (val result = deleteLocalSingleOrLegacy(items)) {
            is LegacyDeleteResult.Deleted -> result.deletedIds
            is LegacyDeleteResult.RequiresUserConsent -> result.deletedIds
        }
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

    companion object {
        const val DELETE_REQUEST_CHUNK_SIZE = 250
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
