package com.cista.app.domain

import android.content.Context
import android.net.Uri
import com.cista.app.core.TelegramApiException
import com.cista.app.data.local.ChunkDao
import com.cista.app.data.local.MediaDao
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.SecureConfigStore
import com.cista.app.data.local.SyncState
import com.cista.app.data.local.TelegramChunkEntity
import com.cista.app.data.media.MediaMetadataExtractor
import com.cista.app.data.media.MediaStoreScanner
import com.cista.app.data.media.PreviewStorageManager
import com.cista.app.data.media.TelegramCaptionFormatter
import com.cista.app.data.media.ThumbnailGenerator
import com.cista.app.data.telegram.FileChunker
import com.cista.app.data.telegram.TelegramBotApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

enum class TrashDeletionScope {
    DEVICE_ONLY,
    TELEGRAM_ONLY,
    BOTH
}

class MediaTransferEngine(
    private val context: Context,
    private val api: TelegramBotApiClient,
    private val configStore: SecureConfigStore,
    private val mediaDao: MediaDao,
    private val chunkDao: ChunkDao,
    private val metadataExtractor: MediaMetadataExtractor,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val previewStorage: PreviewStorageManager,
    private val scanner: MediaStoreScanner
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val workDir: File
        get() = File(context.cacheDir, "cista_transfer_work").apply { mkdirs() }

    /**
     * Uploads a single local photo or video faithfully (no compression) with Spanish HTML metadata.
     * - Persists both 320px JPEG thumb and crisp ~900px WebP preview in noBackupFilesDir.
     * - Deduplicates via SHA-256 against already-backed-up items.
     * - <= 20 MB: single sendDocument message with live throttled progress.
     * - > 20 MB: disk-bounded streaming 19 MB chunks via FileChunker.splitStreaming with immediate
     *   per-part persistence and exact resume on interruption.
     */
    suspend fun uploadMediaItem(
        item: MediaItemEntity,
        onProgress: suspend (Float) -> Unit = {},
        onStatusMessage: suspend (String) -> Unit = {}
    ): MediaItemEntity = withContext(Dispatchers.IO) {
        val cfg = configStore.awaitSecretsLoaded()
        require(cfg.isConfigured) { "Configura tu bot y canal de Telegram primero." }
        val localUriStr = item.localUri
            ?: throw IllegalStateException("Este elemento ya no tiene copia local en el teléfono.")
        val localUri = Uri.parse(localUriStr)

        mediaDao.updateSyncState(item.id, SyncState.UPLOADING, null)
        onStatusMessage("Analizando metadatos y verificando duplicados…")

        val sha256 = item.sha256 ?: metadataExtractor.computeSha256(localUri)

        // Exact SHA-256 deduplication check
        val duplicate = mediaDao.findBackedUpByHash(sha256)
        if (duplicate != null && duplicate.id != item.id) {
            val linked = item.copy(
                sha256 = sha256,
                syncState = SyncState.BACKED_UP,
                telegramMessageId = duplicate.telegramMessageId,
                telegramFileId = duplicate.telegramFileId,
                telegramThumbFileId = duplicate.telegramThumbFileId,
                telegramTopicId = duplicate.telegramTopicId,
                isChunked = duplicate.isChunked,
                chunkCount = duplicate.chunkCount,
                localThumbPath = duplicate.localThumbPath ?: item.localThumbPath,
                localHdPreviewPath = duplicate.localHdPreviewPath ?: item.localHdPreviewPath,
                metadataJson = duplicate.metadataJson ?: item.metadataJson,
                lastError = null,
                verifiedAt = System.currentTimeMillis()
            )
            mediaDao.upsert(linked)
            if (duplicate.isChunked) {
                val dupChunks = chunkDao.getChunksForMedia(duplicate.id)
                if (dupChunks.isNotEmpty()) {
                    chunkDao.upsertAll(dupChunks.map { it.copy(mediaId = linked.id) })
                }
            }
            onProgress(1f)
            onStatusMessage("Ya existía en Telegram (duplicado evitado).")
            return@withContext linked
        }

        val now = System.currentTimeMillis()
        val richMeta = metadataExtractor.extractMetadata(item, now)
        val metadataJson = json.encodeToString(richMeta)
        val previews = thumbnailGenerator.generateUploadPreviews(
            localUri = localUri,
            mediaId = item.id,
            mediaType = item.mediaType,
            generateHdWebp = cfg.hdCloudPreviewsEnabled,
            hdBudgetMb = cfg.hdPreviewBudgetMb
        )
        val thumbFile = previews.telegramThumbFile
        val hdPreviewFile = previews.hdPreviewFile

        if (thumbFile != null || hdPreviewFile != null) {
            mediaDao.updatePreviewPaths(
                id = item.id,
                localThumbPath = thumbFile?.absolutePath ?: item.localThumbPath,
                localHdPreviewPath = hdPreviewFile?.absolutePath ?: item.localHdPreviewPath
            )
        }

        val progressScope = this
        val updatedEntity = if (!FileChunker.needsChunking(item.sizeBytes)) {
            val tempCopy = copyUriToTempFile(localUri, "upload_${item.id}_${sanitizeFileName(item.fileName)}")
            try {
                val caption = TelegramCaptionFormatter.formatPrimaryCaption(
                    meta = richMeta,
                    includeGps = cfg.includeGpsInCaption,
                    chunkInfo = null,
                    extraUserTags = item.tagsList
                )
                onStatusMessage("Subiendo original (${item.fileName})…")
                val msg = executeWithRateLimitRetry(onStatusMessage) {
                    api.sendDocument(
                        token = cfg.botToken,
                        chatId = cfg.chatId,
                        file = tempCopy,
                        uploadFileName = item.fileName,
                        mimeType = item.mimeType,
                        captionHtml = caption,
                        thumbnailFile = thumbFile,
                        topicId = cfg.selectedTopicId,
                        onProgress = { fraction ->
                            progressScope.launch { onProgress(fraction) }
                        }
                    )
                }
                onProgress(1f)

                val doc = msg.document
                    ?: throw IllegalStateException("Telegram no devolvió el identificador del archivo.")

                item.copy(
                    sha256 = sha256,
                    width = richMeta.width.takeIf { it > 0 } ?: item.width,
                    height = richMeta.height.takeIf { it > 0 } ?: item.height,
                    durationMs = richMeta.durationMs.takeIf { it > 0L } ?: item.durationMs,
                    syncState = SyncState.BACKED_UP,
                    telegramMessageId = msg.messageId,
                    telegramFileId = doc.fileId,
                    telegramThumbFileId = doc.thumbnail?.fileId,
                    telegramTopicId = cfg.selectedTopicId,
                    isChunked = false,
                    chunkCount = 1,
                    localThumbPath = thumbFile?.absolutePath ?: item.localThumbPath,
                    localHdPreviewPath = hdPreviewFile?.absolutePath ?: item.localHdPreviewPath,
                    metadataJson = metadataJson,
                    lastError = null,
                    verifiedAt = System.currentTimeMillis()
                )
            } finally {
                tempCopy.delete()
            }
        } else {
            val chunkWork = File(workDir, "chunks_${item.id}").apply { mkdirs() }
            try {
                val expectedTotalParts = FileChunker.calculatePartCount(item.sizeBytes)
                val existingChunksByPart = chunkDao.getChunksForMedia(item.id)
                    .filter { it.totalParts == expectedTotalParts }
                    .associateBy { it.partIndex }

                if (item.sha256 != sha256) {
                    mediaDao.updateSha256(item.id, sha256)
                }

                val uploadedChunks = mutableListOf<TelegramChunkEntity>()
                var firstMessageId: Long? = existingChunksByPart[1]?.messageId
                var firstThumbFileId: String? = item.telegramThumbFileId

                onStatusMessage("Transmitiendo archivo grande en partes de 19 MB…")
                val computedSha = context.contentResolver.openInputStream(localUri)?.use { stream ->
                    FileChunker.splitStreaming(
                        input = stream,
                        originalFileName = item.fileName,
                        totalSizeBytes = item.sizeBytes,
                        workDir = chunkWork,
                        chunkSizeBytes = FileChunker.DEFAULT_CHUNK_SIZE_BYTES
                    ) { partIndex, totalParts, partFile, partSha256 ->
                        val alreadyUploaded = existingChunksByPart[partIndex]
                        if (alreadyUploaded != null &&
                            alreadyUploaded.partSha256.equals(partSha256, ignoreCase = true)
                        ) {
                            uploadedChunks.add(alreadyUploaded)
                            onStatusMessage("Parte $partIndex/$totalParts ya estaba en Telegram (retomando)…")
                            onProgress(partIndex.toFloat() / totalParts.toFloat())
                            return@splitStreaming
                        }

                        val uploadName = FileChunker.chunkUploadFileName(item.fileName, partIndex, totalParts)
                        val partSize = partFile.length()
                        onStatusMessage("Subiendo parte $partIndex/$totalParts de ${item.fileName}…")
                        val caption = if (partIndex == 1) {
                            TelegramCaptionFormatter.formatPrimaryCaption(
                                meta = richMeta,
                                includeGps = cfg.includeGpsInCaption,
                                chunkInfo = partIndex to totalParts,
                                extraUserTags = item.tagsList
                            )
                        } else {
                            TelegramCaptionFormatter.formatContinuationPartCaption(
                                originalFileName = item.fileName,
                                partIndex = partIndex,
                                totalParts = totalParts
                            )
                        }

                        val baseProgress = (partIndex - 1).toFloat() / totalParts.toFloat()
                        val partWeight = 1f / totalParts.toFloat()
                        val msg = executeWithRateLimitRetry(onStatusMessage) {
                            api.sendDocument(
                                token = cfg.botToken,
                                chatId = cfg.chatId,
                                file = partFile,
                                uploadFileName = uploadName,
                                mimeType = "application/octet-stream",
                                captionHtml = caption,
                                thumbnailFile = if (partIndex == 1) thumbFile else null,
                                topicId = cfg.selectedTopicId,
                                onProgress = { partFraction ->
                                    progressScope.launch {
                                        onProgress((baseProgress + partFraction * partWeight).coerceIn(0f, 1f))
                                    }
                                }
                            )
                        }
                        val doc = msg.document
                            ?: throw IllegalStateException("Telegram no devolvió el file_id de la parte $partIndex.")

                        if (partIndex == 1) {
                            firstMessageId = msg.messageId
                            firstThumbFileId = doc.thumbnail?.fileId
                            if (!firstThumbFileId.isNullOrBlank()) {
                                mediaDao.updateTelegramThumbFileId(item.id, firstThumbFileId!!)
                            }
                        }

                        val chunkEntity = TelegramChunkEntity(
                            mediaId = item.id,
                            partIndex = partIndex,
                            totalParts = totalParts,
                            fileId = doc.fileId,
                            messageId = msg.messageId,
                            sizeBytes = partSize,
                            partSha256 = partSha256
                        )
                        chunkDao.upsert(chunkEntity)
                        uploadedChunks.add(chunkEntity)
                        onProgress(partIndex.toFloat() / totalParts.toFloat())
                        if (partIndex < totalParts) {
                            delay(3_200L)
                        }
                    }
                } ?: throw IllegalStateException("No se pudo leer el archivo local para dividirlo.")

                item.copy(
                    sha256 = computedSha,
                    width = richMeta.width.takeIf { it > 0 } ?: item.width,
                    height = richMeta.height.takeIf { it > 0 } ?: item.height,
                    durationMs = richMeta.durationMs.takeIf { it > 0L } ?: item.durationMs,
                    syncState = SyncState.BACKED_UP,
                    telegramMessageId = firstMessageId ?: uploadedChunks.firstOrNull()?.messageId,
                    telegramFileId = uploadedChunks.firstOrNull()?.fileId,
                    telegramThumbFileId = firstThumbFileId,
                    telegramTopicId = cfg.selectedTopicId,
                    isChunked = true,
                    chunkCount = uploadedChunks.size,
                    localThumbPath = thumbFile?.absolutePath ?: item.localThumbPath,
                    localHdPreviewPath = hdPreviewFile?.absolutePath ?: item.localHdPreviewPath,
                    metadataJson = metadataJson,
                    lastError = null,
                    verifiedAt = System.currentTimeMillis()
                )
            } finally {
                chunkWork.deleteRecursively()
            }
        }

        mediaDao.upsert(updatedEntity)
        updatedEntity
    }

    /**
     * Downloads a lightweight Telegram thumbnail (~15-40 KB) to persistent noBackupFilesDir storage.
     */
    suspend fun ensureCloudThumbnail(item: MediaItemEntity): File? = withContext(Dispatchers.IO) {
        val existingPath = item.localThumbPath?.let(::File)
        if (existingPath != null && existingPath.isFile && existingPath.length() > 0L) {
            previewStorage.touch(existingPath)
            return@withContext existingPath
        }
        val deterministic = previewStorage.thumbFileFor(item.id)
        if (deterministic.isFile && deterministic.length() > 0L) {
            previewStorage.touch(deterministic)
            mediaDao.updateLocalThumbPath(item.id, deterministic.absolutePath)
            return@withContext deterministic
        }
        val thumbFileId = item.telegramThumbFileId ?: return@withContext null
        val cfg = configStore.awaitSecretsLoaded()
        if (!cfg.isConfigured) return@withContext null

        return@withContext runCatching {
            api.downloadFile(cfg.botToken, thumbFileId, deterministic)
            mediaDao.updateLocalThumbPath(item.id, deterministic.absolutePath)
            deterministic
        }.getOrNull()
    }

    /**
     * Downloads (and transparently reassembles if >20 MB) a cloud item either to local preview cache
     * (enforcing 500 MB LRU cap) or straight into the device's Gallery (MediaStore), deleting the
     * duplicate temp download after saving to the gallery.
     */
    suspend fun downloadMediaItem(
        item: MediaItemEntity,
        saveToDeviceGallery: Boolean,
        onProgress: suspend (Float) -> Unit = {},
        onStatusMessage: suspend (String) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val cfg = configStore.awaitSecretsLoaded()
        require(cfg.isConfigured) { "Configura tu bot y canal de Telegram primero." }

        val cached = item.cachedCloudPath?.let(::File)
        val progressScope = this
        val readyFile = if (cached != null && cached.isFile && cached.length() > 0L) {
            previewStorage.touch(cached)
            onProgress(1f)
            cached
        } else {
            val prevState = item.syncState
            mediaDao.updateSyncState(item.id, SyncState.DOWNLOADING, null)
            try {
                val targetFile = previewStorage.cloudCacheFileFor(item.id, item.fileName)
                if (!item.isChunked) {
                    val fileId = item.telegramFileId
                        ?: throw IllegalStateException("Este archivo no tiene identificador de Telegram.")
                    onStatusMessage("Descargando ${item.fileName} desde Telegram…")
                    executeWithRateLimitRetry(onStatusMessage) {
                        api.downloadFile(cfg.botToken, fileId, targetFile) { p ->
                            progressScope.launch { onProgress(p) }
                        }
                    }
                    onProgress(1f)
                } else {
                    val chunks = chunkDao.getChunksForMedia(item.id).sortedBy { it.partIndex }
                    require(chunks.isNotEmpty()) { "Faltan las referencias de partes en el índice." }
                    val partWork = File(workDir, "dl_${item.id}").apply { mkdirs() }
                    try {
                        val partFiles = mutableListOf<File>()
                        for ((idx, chunk) in chunks.withIndex()) {
                            onStatusMessage("Descargando parte ${chunk.partIndex}/${chunk.totalParts}…")
                            val partDest = File(partWork, "part_${chunk.partIndex}.bin")
                            val base = idx.toFloat() / chunks.size.toFloat()
                            val weight = 0.92f / chunks.size.toFloat()
                            executeWithRateLimitRetry(onStatusMessage) {
                                api.downloadFile(cfg.botToken, chunk.fileId, partDest) { p ->
                                    progressScope.launch {
                                        onProgress((base + p * weight).coerceIn(0f, 0.92f))
                                    }
                                }
                            }
                            partFiles.add(partDest)
                            onProgress(((idx + 1).toFloat() / chunks.size.toFloat()) * 0.92f)
                        }
                        onStatusMessage("Reensamblando archivo original…")
                        FileChunker.reassemble(
                            orderedPartFiles = partFiles,
                            outputFile = targetFile,
                            expectedFullSha256 = item.sha256
                        )
                        onProgress(1f)
                    } finally {
                        partWork.deleteRecursively()
                    }
                }
                previewStorage.touch(targetFile)
                previewStorage.evictLruIfNeeded(
                    previewStorage.cloudCacheDir,
                    PreviewStorageManager.DEFAULT_CLOUD_CACHE_CAP_BYTES
                )
                mediaDao.updateCachedCloudPath(item.id, targetFile.absolutePath)
                mediaDao.updateSyncState(
                    item.id,
                    if (item.hasLocalCopy) SyncState.BACKED_UP else SyncState.CLOUD_ONLY,
                    null
                )
                targetFile
            } catch (ce: CancellationException) {
                mediaDao.updateSyncState(item.id, prevState, null)
                throw ce
            } catch (t: Throwable) {
                mediaDao.updateSyncState(item.id, prevState, t.localizedMessage)
                throw t
            }
        }

        if (saveToDeviceGallery && !item.hasLocalCopy) {
            onStatusMessage("Guardando en la galería del teléfono…")
            val savedUri = scanner.saveFileToDeviceGallery(
                sourceFile = readyFile,
                fileName = item.fileName,
                mimeType = item.mimeType,
                mediaType = item.mediaType,
                dateTakenMillis = item.dateTaken,
                bucketName = item.bucketName
            )
            if (savedUri != null) {
                // Remove duplicate temporary copy in cloudCacheDir after restoring into MediaStore
                runCatching { readyFile.delete() }
                mediaDao.upsert(
                    item.copy(
                        localUri = savedUri.toString(),
                        syncState = SyncState.BACKED_UP,
                        cachedCloudPath = null
                    )
                )
            }
        }

        readyFile
    }

    /**
     * Permanently removes items from Cista.'s Trash according to the user's chosen scope:
     * DEVICE_ONLY, TELEGRAM_ONLY, or BOTH.
     */
    suspend fun deleteFromTrash(
        items: List<MediaItemEntity>,
        scope: TrashDeletionScope
    ): Int = withContext(Dispatchers.IO) {
        val cfg = configStore.awaitSecretsLoaded()
        var processed = 0

        for (item in items) {
            if (scope == TrashDeletionScope.TELEGRAM_ONLY || scope == TrashDeletionScope.BOTH) {
                if (cfg.isConfigured) {
                    if (item.isChunked) {
                        val chunks = chunkDao.getChunksForMedia(item.id)
                        for (c in chunks) {
                            runCatching { api.deleteMessage(cfg.botToken, cfg.chatId, c.messageId) }
                        }
                        chunkDao.deleteForMedia(item.id)
                    } else if (item.telegramMessageId != null) {
                        runCatching { api.deleteMessage(cfg.botToken, cfg.chatId, item.telegramMessageId) }
                    }
                }
            }

            if (scope == TrashDeletionScope.DEVICE_ONLY || scope == TrashDeletionScope.BOTH) {
                item.cachedCloudPath?.let { runCatching { File(it).delete() } }
                if (scope == TrashDeletionScope.BOTH) {
                    item.localThumbPath?.let { runCatching { File(it).delete() } }
                    item.localHdPreviewPath?.let { runCatching { File(it).delete() } }
                }
                // Attempt direct MediaStore deletion for Android 8-9 or owned files
                if (item.hasLocalCopy) {
                    runCatching { scanner.deleteLocalLegacy(listOf(item)) }
                }
            }

            when (scope) {
                TrashDeletionScope.DEVICE_ONLY -> {
                    if (item.isInCloud) {
                        mediaDao.upsert(
                            item.copy(
                                localUri = null,
                                mediaStoreId = null,
                                cachedCloudPath = null,
                                syncState = SyncState.CLOUD_ONLY,
                                isTrashed = false,
                                trashedAt = null
                            )
                        )
                    } else {
                        mediaDao.deleteByIds(listOf(item.id))
                    }
                }
                TrashDeletionScope.TELEGRAM_ONLY -> {
                    if (item.hasLocalCopy) {
                        mediaDao.upsert(
                            item.copy(
                                syncState = SyncState.LOCAL_ONLY,
                                telegramMessageId = null,
                                telegramFileId = null,
                                telegramThumbFileId = null,
                                isChunked = false,
                                chunkCount = 1,
                                verifiedAt = null,
                                isTrashed = false,
                                trashedAt = null
                            )
                        )
                    } else {
                        mediaDao.deleteByIds(listOf(item.id))
                    }
                }
                TrashDeletionScope.BOTH -> {
                    mediaDao.deleteByIds(listOf(item.id))
                }
            }
            processed++
        }
        processed
    }

    fun clearPreviewCache(): Long = previewStorage.clearCloudCache()

    fun clearHdPreviews(): Long = previewStorage.clearHdPreviews()

    fun previewCacheSizeBytes(): Long = previewStorage.dirSizeBytes(previewStorage.cloudCacheDir)

    fun hdPreviewsSizeBytes(): Long = previewStorage.dirSizeBytes(previewStorage.hdPreviewsDir)

    private suspend fun <T> executeWithRateLimitRetry(
        onStatusMessage: suspend (String) -> Unit,
        maxRetries: Int = 3,
        block: suspend () -> T
    ): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (ex: TelegramApiException) {
                if (ex.errorCode == 429 && attempt < maxRetries) {
                    val waitSec = (ex.retryAfterSeconds ?: 15).coerceIn(2, 600)
                    // If Telegram requests > 60s wait, let WorkManager handle backoff cleanly instead of holding a thread
                    if (waitSec > 60) {
                        throw ex
                    }
                    for (remaining in waitSec downTo 1) {
                        onStatusMessage("Pausa breve para respetar el límite de Telegram: reanudando en ${remaining} s…")
                        delay(1_000L)
                    }
                    attempt++
                } else {
                    throw ex
                }
            }
        }
    }

    private fun copyUriToTempFile(uri: Uri, name: String): File {
        val dest = File(workDir, name)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { out ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        } ?: throw IllegalStateException("No se pudo abrir el archivo local.")
        return dest
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }
}
