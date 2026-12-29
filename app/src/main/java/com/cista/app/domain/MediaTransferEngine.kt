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
import com.cista.app.data.media.TelegramCaptionFormatter
import com.cista.app.data.media.ThumbnailGenerator
import com.cista.app.data.telegram.FileChunker
import com.cista.app.data.telegram.TelegramBotApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    private val scanner: MediaStoreScanner
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val workDir: File
        get() = File(context.cacheDir, "cista_transfer_work").apply { mkdirs() }

    private val previewCacheDir: File
        get() = File(context.cacheDir, "cista_cloud_previews").apply { mkdirs() }

    /**
     * Uploads a single local photo or video faithfully (no compression) with Spanish HTML metadata.
     * - Deduplicates via SHA-256 against already-backed-up items.
     * - <= 20 MB: single sendDocument message.
     * - > 20 MB: transparent 19 MB chunks via FileChunker.
     */
    suspend fun uploadMediaItem(
        item: MediaItemEntity,
        onProgress: suspend (Float) -> Unit = {},
        onStatusMessage: suspend (String) -> Unit = {}
    ): MediaItemEntity = withContext(Dispatchers.IO) {
        val cfg = configStore.config.value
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
        val thumbFile = thumbnailGenerator.generateTelegramThumbnail(item.id, localUri, item.mediaType)

        val updatedEntity = if (!FileChunker.needsChunking(item.sizeBytes)) {
            // <= 20 MB: upload intact original bytes in a single message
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
                        onProgress = { p -> /* invoked synchronously on IO */ }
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
                    metadataJson = metadataJson,
                    lastError = null,
                    verifiedAt = System.currentTimeMillis()
                )
            } finally {
                tempCopy.delete()
            }
        } else {
            // > 20 MB: transparent 19 MB chunking & manifest storage
            val chunkWork = File(workDir, "chunks_${item.id}").apply { mkdirs() }
            try {
                onStatusMessage("Dividiendo archivo grande en partes de 19 MB…")
                val (computedSha, specs) = context.contentResolver.openInputStream(localUri)?.use { stream ->
                    FileChunker.splitStream(
                        input = stream,
                        originalFileName = item.fileName,
                        totalSizeBytes = item.sizeBytes,
                        workDir = chunkWork
                    )
                } ?: throw IllegalStateException("No se pudo leer el archivo local para dividirlo.")

                val existingChunksByPart = chunkDao.getChunksForMedia(item.id)
                    .filter { it.totalParts == specs.size }
                    .associateBy { it.partIndex }

                if (item.sha256 != computedSha) {
                    mediaDao.updateSha256(item.id, computedSha)
                }

                val uploadedChunks = mutableListOf<TelegramChunkEntity>()
                var firstMessageId: Long? = existingChunksByPart[1]?.messageId
                var firstThumbFileId: String? = item.telegramThumbFileId

                for ((idx, spec) in specs.withIndex()) {
                    val alreadyUploaded = existingChunksByPart[spec.partIndex]
                    if (alreadyUploaded != null && alreadyUploaded.partSha256.equals(spec.sha256, ignoreCase = true)) {
                        uploadedChunks.add(alreadyUploaded)
                        spec.file.delete()
                        onStatusMessage("Parte ${spec.partIndex}/${spec.totalParts} ya estaba en Telegram (retomando)…")
                        onProgress((idx + 1).toFloat() / specs.size.toFloat())
                        continue
                    }

                    onStatusMessage("Subiendo parte ${spec.partIndex}/${spec.totalParts} de ${item.fileName}…")
                    val caption = if (spec.partIndex == 1) {
                        TelegramCaptionFormatter.formatPrimaryCaption(
                            meta = richMeta,
                            includeGps = cfg.includeGpsInCaption,
                            chunkInfo = spec.partIndex to spec.totalParts,
                            extraUserTags = item.tagsList
                        )
                    } else {
                        TelegramCaptionFormatter.formatContinuationPartCaption(
                            originalFileName = item.fileName,
                            partIndex = spec.partIndex,
                            totalParts = spec.totalParts
                        )
                    }

                    val msg = executeWithRateLimitRetry(onStatusMessage) {
                        api.sendDocument(
                            token = cfg.botToken,
                            chatId = cfg.chatId,
                            file = spec.file,
                            uploadFileName = spec.uploadName,
                            mimeType = "application/octet-stream",
                            captionHtml = caption,
                            thumbnailFile = if (spec.partIndex == 1) thumbFile else null,
                            topicId = cfg.selectedTopicId
                        )
                    }
                    val doc = msg.document
                        ?: throw IllegalStateException("Telegram no devolvió el file_id de la parte ${spec.partIndex}.")
                    if (spec.partIndex == 1) {
                        firstMessageId = msg.messageId
                        firstThumbFileId = doc.thumbnail?.fileId
                    }
                    val chunkEntity = TelegramChunkEntity(
                        mediaId = item.id,
                        partIndex = spec.partIndex,
                        totalParts = spec.totalParts,
                        fileId = doc.fileId,
                        messageId = msg.messageId,
                        sizeBytes = spec.sizeBytes,
                        partSha256 = spec.sha256
                    )
                    // Persist each uploaded part immediately so interruptions resume right on the next part
                    chunkDao.upsert(chunkEntity)
                    uploadedChunks.add(chunkEntity)
                    spec.file.delete()
                    onProgress((idx + 1).toFloat() / specs.size.toFloat())
                    if (idx < specs.lastIndex) {
                        delay(3_200L) // Respect Telegram channel/group rate pacing
                    }
                }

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
     * Downloads a lightweight Telegram thumbnail (~15-40 KB) to local cache for cloud-only grid previews.
     */
    suspend fun ensureCloudThumbnail(item: MediaItemEntity): File? = withContext(Dispatchers.IO) {
        val existingPath = item.localThumbPath?.let(::File)
        if (existingPath != null && existingPath.exists() && existingPath.length() > 0L) {
            return@withContext existingPath
        }
        val thumbFileId = item.telegramThumbFileId ?: return@withContext null
        val cfg = configStore.config.value
        if (!cfg.isConfigured) return@withContext null

        val dest = thumbnailGenerator.getCachedThumbFile(item.id)
        return@withContext runCatching {
            api.downloadFile(cfg.botToken, thumbFileId, dest)
            mediaDao.updateLocalThumbPath(item.id, dest.absolutePath)
            dest
        }.getOrNull()
    }

    /**
     * Downloads (and transparently reassembles if >20 MB) a cloud item either to local preview cache
     * or straight into the device's Gallery (MediaStore).
     */
    suspend fun downloadMediaItem(
        item: MediaItemEntity,
        saveToDeviceGallery: Boolean,
        onProgress: suspend (Float) -> Unit = {},
        onStatusMessage: suspend (String) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val cfg = configStore.config.value
        require(cfg.isConfigured) { "Configura tu bot y canal de Telegram primero." }

        val cached = item.cachedCloudPath?.let(::File)
        val readyFile = if (cached != null && cached.exists() && cached.length() > 0L) {
            onProgress(1f)
            cached
        } else {
            val prevState = item.syncState
            mediaDao.updateSyncState(item.id, SyncState.DOWNLOADING, null)
            try {
                val targetFile = File(previewCacheDir, "${item.id}_${sanitizeFileName(item.fileName)}")
                if (!item.isChunked) {
                    val fileId = item.telegramFileId
                        ?: throw IllegalStateException("Este archivo no tiene identificador de Telegram.")
                    onStatusMessage("Descargando ${item.fileName} desde Telegram…")
                    api.downloadFile(cfg.botToken, fileId, targetFile) { p ->
                        // Best-effort sync callback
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
                            executeWithRateLimitRetry(onStatusMessage) {
                                api.downloadFile(cfg.botToken, chunk.fileId, partDest)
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
                mediaDao.updateCachedCloudPath(item.id, targetFile.absolutePath)
                mediaDao.updateSyncState(
                    item.id,
                    if (item.hasLocalCopy) SyncState.BACKED_UP else SyncState.CLOUD_ONLY,
                    null
                )
                targetFile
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
                mediaType = item.mediaType
            )
            if (savedUri != null) {
                mediaDao.upsert(
                    item.copy(
                        localUri = savedUri.toString(),
                        syncState = SyncState.BACKED_UP,
                        cachedCloudPath = readyFile.absolutePath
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
        val cfg = configStore.config.value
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
                item.cachedCloudPath?.let { File(it).delete() }
            }

            when (scope) {
                TrashDeletionScope.DEVICE_ONLY -> {
                    if (item.isInCloud) {
                        mediaDao.upsert(
                            item.copy(
                                localUri = null,
                                mediaStoreId = null,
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

    fun clearPreviewCache(): Long {
        var freed = 0L
        previewCacheDir.listFiles()?.forEach { file ->
            freed += file.length()
            file.delete()
        }
        return freed
    }

    fun previewCacheSizeBytes(): Long {
        return previewCacheDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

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
                    val waitSec = (ex.retryAfterSeconds ?: 15).coerceIn(2, 90)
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
