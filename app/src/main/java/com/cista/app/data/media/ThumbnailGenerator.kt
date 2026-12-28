package com.cista.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.cista.app.data.local.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ThumbnailGenerator(private val context: Context) {

    private val thumbDir: File
        get() = File(context.cacheDir, "cista_thumbs").apply { mkdirs() }

    /**
     * Produces a lightweight JPEG thumbnail (<= 320px, <= 180 KB) suitable both for
     * attaching to Telegram's sendDocument(thumbnail=...) and instant local grid previews.
     */
    suspend fun generateTelegramThumbnail(
        mediaId: String,
        localUri: Uri,
        mediaType: MediaType
    ): File? = withContext(Dispatchers.IO) {
        val bitmap = try {
            if (mediaType == MediaType.VIDEO) {
                decodeVideoFrame(localUri)
            } else {
                decodeScaledPhoto(localUri, maxDimension = 320)
            }
        } catch (_: Throwable) {
            null
        } ?: return@withContext null

        val outFile = File(thumbDir, "${mediaId}_thumb.jpg")
        try {
            var quality = 82
            while (quality >= 40) {
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
                }
                if (outFile.length() <= 180_000L) break
                quality -= 12
            }
            outFile.takeIf { it.exists() && it.length() > 0L }
        } finally {
            bitmap.recycle()
        }
    }

    fun getCachedThumbFile(mediaId: String): File = File(thumbDir, "${mediaId}_thumb.jpg")

    private fun decodeVideoFrame(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return null
            scaleBitmap(raw, 320)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeScaledPhoto(uri: Uri, maxDimension: Int): Bitmap? {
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
        return scaleBitmap(decoded, maxDimension)
    }

    private fun scaleBitmap(source: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= maxDim) return source
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (source.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        if (scaled != source) source.recycle()
        return scaled
    }
}
