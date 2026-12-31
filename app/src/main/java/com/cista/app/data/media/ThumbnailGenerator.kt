package com.cista.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.cista.app.data.local.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class GeneratedPreviews(
    val telegramThumbFile: File?,
    val hdPreviewFile: File?
)

class ThumbnailGenerator(
    private val context: Context,
    private val previewStorage: PreviewStorageManager
) {

    /**
     * Generates persistent dual-tier previews:
     * - 320px JPEG (<= 180 KB) saved in noBackupFilesDir/cista_thumbs (attached to Telegram + grid fallback)
     * - Optional crisp ~900px WebP saved in noBackupFilesDir/cista_previews_hd with LRU budget enforcement
     * Applies EXIF orientation matrix to photos so vertical shots are never rotated 90 degrees.
     */
    suspend fun generateUploadPreviews(
        localUri: Uri,
        mediaId: String,
        mediaType: MediaType,
        generateHdWebp: Boolean,
        hdBudgetMb: Int
    ): GeneratedPreviews = withContext(Dispatchers.IO) {
        val targetMaxDim = if (generateHdWebp) HD_PREVIEW_MAX_DIM else TG_THUMB_MAX_DIM
        val decoded = runCatching {
            if (mediaType == MediaType.VIDEO) {
                decodeVideoFrame(localUri, targetMaxDim)
            } else {
                decodeOrientedPhoto(localUri, targetMaxDim)
            }
        }.getOrNull() ?: return@withContext GeneratedPreviews(null, null)

        var tgThumbFile: File? = null
        var hdFile: File? = null
        try {
            // 1. Always write lightweight 320px JPEG for Telegram thumbnail attachment
            val thumbBitmap = scaleCopyOrReuse(decoded, TG_THUMB_MAX_DIM)
            try {
                val outThumb = previewStorage.thumbFileFor(mediaId)
                var quality = 82
                while (quality >= 40) {
                    FileOutputStream(outThumb).use { fos ->
                        thumbBitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
                    }
                    if (outThumb.length() <= MAX_TELEGRAM_THUMB_BYTES) break
                    quality -= 12
                }
                tgThumbFile = outThumb.takeIf { it.exists() && it.length() in 1..MAX_TELEGRAM_THUMB_BYTES }
            } finally {
                if (thumbBitmap !== decoded) {
                    thumbBitmap.recycle()
                }
            }

            // 2. Optionally write crisp ~900px WebP local preview for CLOUD_ONLY viewing
            if (generateHdWebp) {
                val outHd = previewStorage.hdPreviewFileFor(mediaId)
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                FileOutputStream(outHd).use { fos ->
                    decoded.compress(format, HD_WEBP_QUALITY, fos)
                }
                hdFile = outHd.takeIf { it.exists() && it.length() > 0L }
                if (hdFile != null) {
                    previewStorage.evictLruIfNeeded(
                        previewStorage.hdPreviewsDir,
                        hdBudgetMb.coerceIn(100, 500).toLong() * 1024L * 1024L
                    )
                }
            }
        } finally {
            decoded.recycle()
        }

        GeneratedPreviews(
            telegramThumbFile = tgThumbFile,
            hdPreviewFile = hdFile
        )
    }

    suspend fun generateTelegramThumbnail(
        mediaId: String,
        localUri: Uri,
        mediaType: MediaType
    ): File? = generateUploadPreviews(
        localUri = localUri,
        mediaId = mediaId,
        mediaType = mediaType,
        generateHdWebp = false,
        hdBudgetMb = 300
    ).telegramThumbFile

    fun getCachedThumbFile(mediaId: String): File = previewStorage.thumbFileFor(mediaId)

    private fun decodeVideoFrame(uri: Uri, maxDim: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDim,
                    maxDim
                ) ?: retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDim,
                    maxDim
                )
            } else {
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            } ?: return null
            scaleBitmapRecycleSource(raw, maxDim)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeOrientedPhoto(uri: Uri, maxDimension: Int): Bitmap? {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > maxDimension * 2 || bounds.outHeight / sample > maxDimension * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        val oriented = applyExifOrientation(decoded, orientation)
        return scaleBitmapRecycleSource(oriented, maxDimension)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.preScale(-1f, 1f)
                matrix.postRotate(90f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.preScale(-1f, 1f)
                matrix.postRotate(270f)
            }
            else -> return bitmap
        }
        val rotated = runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }

    private fun scaleBitmapRecycleSource(source: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= maxDim) return source
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (source.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        if (scaled !== source) source.recycle()
        return scaled
    }

    private fun scaleCopyOrReuse(source: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= maxDim) return source
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (source.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    companion object {
        const val TG_THUMB_MAX_DIM = 320
        const val HD_PREVIEW_MAX_DIM = 900
        const val HD_WEBP_QUALITY = 78
        const val MAX_TELEGRAM_THUMB_BYTES = 180_000L
    }
}
