package com.cista.app.data.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.security.MessageDigest

class MediaMetadataExtractor(private val context: Context) {

    suspend fun extractMetadata(item: MediaItemEntity, nowMillis: Long = System.currentTimeMillis()): RichMediaMetadata =
        withContext(Dispatchers.IO) {
            val uri = item.localUri?.let { Uri.parse(it) }
            if (uri == null) {
                return@withContext RichMediaMetadata(
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    mediaType = item.mediaType.name,
                    sizeBytes = item.sizeBytes,
                    width = item.width,
                    height = item.height,
                    durationMs = item.durationMs,
                    dateTaken = item.dateTaken,
                    dateAdded = nowMillis
                )
            }

            if (item.mediaType == MediaType.VIDEO) {
                extractVideoMetadata(uri, item, nowMillis)
            } else {
                extractPhotoMetadata(uri, item, nowMillis)
            }
        }

    private fun extractPhotoMetadata(
        uri: Uri,
        item: MediaItemEntity,
        nowMillis: Long
    ): RichMediaMetadata {
        val readableUri = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.setRequireOriginal(uri)
            } else {
                uri
            }
        } catch (_: Throwable) {
            uri
        }

        val exif = runCatching {
            openStreamWithFallback(readableUri, uri)?.use { ExifInterface(it) }
        }.getOrNull()

        val width = exif?.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            ?.takeIf { it > 0 } ?: item.width
        val height = exif?.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            ?.takeIf { it > 0 } ?: item.height
        val latLong = exif?.latLong

        return RichMediaMetadata(
            fileName = item.fileName,
            mimeType = item.mimeType,
            mediaType = MediaType.PHOTO.name,
            sizeBytes = item.sizeBytes,
            width = width,
            height = height,
            dateTaken = item.dateTaken,
            dateAdded = nowMillis,
            cameraMake = exif?.getAttribute(ExifInterface.TAG_MAKE)?.trim()?.takeIf { it.isNotEmpty() },
            cameraModel = exif?.getAttribute(ExifInterface.TAG_MODEL)?.trim()?.takeIf { it.isNotEmpty() },
            lensModel = exif?.getAttribute(ExifInterface.TAG_LENS_MODEL)?.trim()?.takeIf { it.isNotEmpty() },
            apertureRaw = exif?.getAttribute(ExifInterface.TAG_F_NUMBER)
                ?: exif?.getAttribute(ExifInterface.TAG_APERTURE_VALUE),
            shutterRaw = exif?.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
            iso = exif?.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                ?: exif?.getAttribute(ExifInterface.TAG_ISO_SPEED),
            focalLengthRaw = exif?.getAttribute(ExifInterface.TAG_FOCAL_LENGTH),
            flashRaw = exif?.getAttributeInt(ExifInterface.TAG_FLASH, -1)?.takeIf { it >= 0 },
            latitude = latLong?.getOrNull(0),
            longitude = latLong?.getOrNull(1)
        )
    }

    private fun extractVideoMetadata(
        uri: Uri,
        item: MediaItemEntity,
        nowMillis: Long
    ): RichMediaMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: item.width
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: item.height
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: item.durationMs
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull()
            val fps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toDoubleOrNull()
            } else null
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?: item.mimeType

            RichMediaMetadata(
                fileName = item.fileName,
                mimeType = item.mimeType,
                mediaType = MediaType.VIDEO.name,
                sizeBytes = item.sizeBytes,
                width = width,
                height = height,
                durationMs = duration,
                dateTaken = item.dateTaken,
                dateAdded = nowMillis,
                frameRate = fps,
                bitrateBps = bitrate,
                videoCodec = mime.substringAfter('/').uppercase()
            )
        } catch (_: Throwable) {
            RichMediaMetadata(
                fileName = item.fileName,
                mimeType = item.mimeType,
                mediaType = MediaType.VIDEO.name,
                sizeBytes = item.sizeBytes,
                width = item.width,
                height = item.height,
                durationMs = item.durationMs,
                dateTaken = item.dateTaken,
                dateAdded = nowMillis
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun computeSha256(uri: Uri): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        } ?: throw IllegalStateException("No se pudo abrir el archivo local para calcular SHA-256.")
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun openStreamWithFallback(primary: Uri, fallback: Uri): InputStream? {
        return try {
            context.contentResolver.openInputStream(primary)
        } catch (_: SecurityException) {
            context.contentResolver.openInputStream(fallback)
        }
    }
}
