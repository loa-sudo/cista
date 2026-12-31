package com.cista.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.palette.graphics.Palette
import com.cista.app.data.local.MediaDao
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.VisualAnalysisUpdate
import com.cista.app.domain.search.ColorClassifier
import com.cista.app.domain.search.SpanishLabelTranslator
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class VisualAnalysisProgress(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val currentFileName: String? = null
)

/**
 * Strictly on-demand offline analyzer (never runs automatically to preserve battery).
 * Extracts dominant color via Palette and Spanish+English concepts via offline ML Kit Image Labeling.
 * Writes results to Room in batches of 10 items to avoid redundant grid invalidations.
 */
class OnDemandVisualAnalyzer(
    private val context: Context,
    private val mediaDao: MediaDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _progress = MutableStateFlow(VisualAnalysisProgress())
    val progress: StateFlow<VisualAnalysisProgress> = _progress.asStateFlow()

    fun startOnDemandAnalysis() {
        if (activeJob?.isActive == true) return
        activeJob = scope.launch {
            val pending = mediaDao.getUnanalyzedMedia()
            if (pending.isEmpty()) {
                _progress.value = VisualAnalysisProgress(isRunning = false, processed = 0, total = 0)
                return@launch
            }

            _progress.value = VisualAnalysisProgress(isRunning = true, processed = 0, total = pending.size)
            MlKitContext.initializeIfNeeded(context.applicationContext)
            val labeler = ImageLabeling.getClient(
                ImageLabelerOptions.Builder()
                    .setConfidenceThreshold(0.58f)
                    .build()
            )

            val pendingUpdates = ArrayList<VisualAnalysisUpdate>(DB_BATCH_SIZE)
            try {
                pending.forEachIndexed { index, item ->
                    _progress.value = VisualAnalysisProgress(
                        isRunning = true,
                        processed = index,
                        total = pending.size,
                        currentFileName = item.fileName
                    )
                    val bitmap = decodeLightweightBitmap(item)
                    if (bitmap != null) {
                        try {
                            val dominantColor = extractDominantColor(bitmap)
                            val labels = extractLabels(labeler, bitmap)
                            pendingUpdates.add(
                                VisualAnalysisUpdate(
                                    id = item.id,
                                    color = dominantColor,
                                    labelsCsv = labels.joinToString(","),
                                    analyzedAt = System.currentTimeMillis()
                                )
                            )
                        } finally {
                            bitmap.recycle()
                        }
                    } else if (item.hasLocalCopy) {
                        pendingUpdates.add(
                            VisualAnalysisUpdate(
                                id = item.id,
                                color = null,
                                labelsCsv = "",
                                analyzedAt = System.currentTimeMillis()
                            )
                        )
                    }

                    if (pendingUpdates.size >= DB_BATCH_SIZE) {
                        mediaDao.updateVisualAnalysisBatch(pendingUpdates.toList())
                        pendingUpdates.clear()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (pendingUpdates.isNotEmpty()) {
                    runCatching { mediaDao.updateVisualAnalysisBatch(pendingUpdates.toList()) }
                    pendingUpdates.clear()
                }
                runCatching { labeler.close() }
                _progress.value = VisualAnalysisProgress(isRunning = false)
            }
        }
    }

    fun stopAnalysis() {
        activeJob?.cancel()
        activeJob = null
        _progress.value = VisualAnalysisProgress(isRunning = false)
    }

    private fun extractDominantColor(bitmap: Bitmap): String? {
        return runCatching {
            val palette = Palette.from(bitmap).maximumColorCount(12).generate()
            val swatch = palette.vibrantSwatch
                ?: palette.dominantSwatch
                ?: palette.mutedSwatch
                ?: palette.lightVibrantSwatch
                ?: palette.darkVibrantSwatch
            swatch?.rgb?.let { ColorClassifier.classifyRgb(it).name }
        }.getOrNull()
    }

    private suspend fun extractLabels(
        labeler: com.google.mlkit.vision.label.ImageLabeler,
        bitmap: Bitmap
    ): List<String> {
        return runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            val detected = labeler.process(image).awaitResult()
            detected
                .sortedByDescending { it.confidence }
                .take(6)
                .flatMap { SpanishLabelTranslator.expandToSpanishAndOriginal(it.text) }
                .distinct()
        }.getOrDefault(emptyList())
    }

    private suspend fun decodeLightweightBitmap(item: MediaItemEntity): Bitmap? = withContext(Dispatchers.IO) {
        val maxDim = 384
        return@withContext runCatching {
            when {
                !item.localUri.isNullOrBlank() -> {
                    val uri = Uri.parse(item.localUri)
                    if (item.mediaType == MediaType.VIDEO) {
                        val retriever = MediaMetadataRetriever()
                        try {
                            retriever.setDataSource(context, uri)
                            val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                ?: retriever.frameAtTime
                            frame?.let { scaleDown(it, maxDim) }
                        } finally {
                            runCatching { retriever.release() }
                        }
                    } else {
                        decodeScaledFromStream(maxDim) { context.contentResolver.openInputStream(uri) }
                    }
                }
                !item.localThumbPath.isNullOrBlank() && File(item.localThumbPath).exists() -> {
                    BitmapFactory.decodeFile(item.localThumbPath)?.let { scaleDown(it, maxDim) }
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun decodeScaledFromStream(
        maxDim: Int,
        opener: () -> java.io.InputStream?
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        opener()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = opener()?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        return scaleDown(decoded, maxDim)
    }

    private fun scaleDown(source: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxDim) return source
        val ratio = maxDim.toFloat() / longest.toFloat()
        val w = (source.width * ratio).toInt().coerceAtLeast(1)
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        if (scaled != source) source.recycle()
        return scaled
    }

    companion object {
        private const val DB_BATCH_SIZE = 10
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { ex ->
        if (cont.isActive) cont.resumeWithException(ex)
    }
    addOnCanceledListener {
        cont.cancel()
    }
}
