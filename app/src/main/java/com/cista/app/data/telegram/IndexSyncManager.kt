package com.cista.app.data.telegram

import android.content.Context
import com.cista.app.data.local.AlbumDao
import com.cista.app.data.local.AlbumMediaCrossRef
import com.cista.app.data.local.ChunkDao
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaDao
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SecureConfigStore
import com.cista.app.data.local.SyncState
import com.cista.app.data.local.TelegramChunkEntity
import com.cista.app.data.local.VirtualAlbumEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Serializable
data class CloudIndexSnapshot(
    val schemaVersion: Int = 1,
    val generatedAt: Long,
    val items: List<CloudIndexedMedia>,
    val albums: List<CloudIndexedAlbum> = emptyList(),
    val albumLinks: List<CloudIndexedAlbumLink> = emptyList()
)

@Serializable
data class CloudIndexedMedia(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val mediaType: String,
    val sizeBytes: Long,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val dateTaken: Long,
    val dateAdded: Long,
    val bucketName: String = "Cámara",
    val sha256: String? = null,
    val telegramMessageId: Long? = null,
    val telegramFileId: String? = null,
    val telegramThumbFileId: String? = null,
    val telegramTopicId: Int? = null,
    val isChunked: Boolean = false,
    val chunkCount: Int = 1,
    val chunks: List<CloudIndexedChunk> = emptyList(),
    val isFavorite: Boolean = false,
    val dsiMark: String = "NONE",
    val dominantColor: String? = null,
    val aiLabelsCsv: String = "",
    val isTrashed: Boolean = false,
    val trashedAt: Long? = null,
    val tagsCsv: String = "",
    val metadataJson: String? = null,
    val verifiedAt: Long? = null
)

@Serializable
data class CloudIndexedChunk(
    val partIndex: Int,
    val totalParts: Int,
    val fileId: String,
    val messageId: Long,
    val sizeBytes: Long,
    val partSha256: String
)

@Serializable
data class CloudIndexedAlbum(
    val id: String,
    val name: String,
    val createdAt: Long
)

@Serializable
data class CloudIndexedAlbumLink(
    val albumId: String,
    val mediaId: String
)

object IndexCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encodeGzip(snapshot: CloudIndexSnapshot): ByteArray {
        val jsonBytes = json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gzip ->
            gzip.write(jsonBytes)
        }
        return out.toByteArray()
    }

    fun decodeGzip(compressedBytes: ByteArray): CloudIndexSnapshot {
        val raw = GZIPInputStream(ByteArrayInputStream(compressedBytes)).use { gzip ->
            gzip.readBytes()
        }
        return json.decodeFromString(CloudIndexSnapshot.serializer(), raw.toString(Charsets.UTF_8))
    }
}

data class RestoreSummary(
    val restoredItems: Int,
    val matchedLocalItems: Int,
    val restoredAlbums: Int
)

class IndexSyncManager(
    private val context: Context,
    private val api: TelegramBotApiClient,
    private val configStore: SecureConfigStore,
    private val mediaDao: MediaDao,
    private val chunkDao: ChunkDao,
    private val albumDao: AlbumDao
) {
    /**
     * Publishes a compressed catalog snapshot (cista-index.json.gz) to the configured Telegram
     * channel/group and pins it so a fresh phone can restore the entire gallery via getChat.
     */
    suspend fun pushIndexToTelegram(): Long = withContext(Dispatchers.IO) {
        val cfg = configStore.awaitSecretsLoaded()
        require(cfg.isConfigured) { "Configura tu bot y canal de Telegram antes de sincronizar el índice." }

        val backedUp = mediaDao.getAllBackedUp()
        val chunksByMedia = chunkDao.getAllChunks().groupBy { it.mediaId }
        val albums = albumDao.getAllAlbums()
        val links = albumDao.getAllLinks()

        val snapshot = CloudIndexSnapshot(
            generatedAt = System.currentTimeMillis(),
            items = backedUp.map { entity ->
                CloudIndexedMedia(
                    id = entity.id,
                    fileName = entity.fileName,
                    mimeType = entity.mimeType,
                    mediaType = entity.mediaType.name,
                    sizeBytes = entity.sizeBytes,
                    width = entity.width,
                    height = entity.height,
                    durationMs = entity.durationMs,
                    dateTaken = entity.dateTaken,
                    dateAdded = entity.dateAdded,
                    bucketName = entity.bucketName,
                    sha256 = entity.sha256,
                    telegramMessageId = entity.telegramMessageId,
                    telegramFileId = entity.telegramFileId,
                    telegramThumbFileId = entity.telegramThumbFileId,
                    telegramTopicId = entity.telegramTopicId,
                    isChunked = entity.isChunked,
                    chunkCount = entity.chunkCount,
                    chunks = chunksByMedia[entity.id].orEmpty().map { c ->
                        CloudIndexedChunk(
                            partIndex = c.partIndex,
                            totalParts = c.totalParts,
                            fileId = c.fileId,
                            messageId = c.messageId,
                            sizeBytes = c.sizeBytes,
                            partSha256 = c.partSha256
                        )
                    },
                    isFavorite = entity.effectiveMark == DsiMark.HEART,
                    dsiMark = entity.effectiveMark.name,
                    dominantColor = entity.dominantColor,
                    aiLabelsCsv = entity.aiLabelsCsv,
                    isTrashed = entity.isTrashed,
                    trashedAt = entity.trashedAt,
                    tagsCsv = entity.tagsCsv,
                    metadataJson = entity.metadataJson,
                    verifiedAt = entity.verifiedAt
                )
            },
            albums = albums.map { CloudIndexedAlbum(it.id, it.name, it.createdAt) },
            albumLinks = links.map { CloudIndexedAlbumLink(it.albumId, it.mediaId) }
        )

        val gzBytes = IndexCodec.encodeGzip(snapshot)
        val tmpFile = File(context.cacheDir, "cista-index.json.gz")
        tmpFile.writeBytes(gzBytes)

        val caption = "🗂️ <b>Índice de respaldo de Cista.</b>\n" +
            "Elementos respaldados: <b>${backedUp.size}</b> · Álbumes virtuales: <b>${albums.size}</b>\n" +
            "No borres este mensaje fijado: permite recuperar toda tu galería al cambiar de teléfono."

        val msg = api.sendDocument(
            token = cfg.botToken,
            chatId = cfg.chatId,
            file = tmpFile,
            uploadFileName = "cista-index.json.gz",
            mimeType = "application/gzip",
            captionHtml = caption,
            topicId = cfg.selectedTopicId,
            disableNotification = true
        )

        // Pin the latest index message silently; delete previous index snapshot if we know it
        runCatching { api.pinChatMessage(cfg.botToken, cfg.chatId, msg.messageId, disableNotification = true) }
        val prevMsgId = cfg.pinnedIndexMessageId
        if (prevMsgId != null && prevMsgId != msg.messageId) {
            runCatching { api.deleteMessage(cfg.botToken, cfg.chatId, prevMsgId) }
        }

        configStore.update {
            it.copy(
                pinnedIndexMessageId = msg.messageId,
                lastIndexSyncAt = System.currentTimeMillis()
            )
        }
        tmpFile.delete()
        msg.messageId
    }

    /**
     * Checks the pinned message in Telegram via getChat, downloads cista-index.json.gz,
     * and merges cloud records into local Room DB without clobbering existing local URIs.
     */
    suspend fun restoreIndexFromTelegram(explicitFileId: String? = null): RestoreSummary =
        withContext(Dispatchers.IO) {
            val cfg = configStore.awaitSecretsLoaded()
            require(cfg.isConfigured) { "Configura Telegram antes de restaurar el índice." }

            val fileId = explicitFileId ?: run {
                val chat = api.getChat(cfg.botToken, cfg.chatId)
                val pinnedDoc = chat.pinnedMessage?.document
                    ?.takeIf { it.fileName?.startsWith("cista-index") == true }
                    ?: return@withContext RestoreSummary(0, 0, 0)
                configStore.update { it.copy(pinnedIndexMessageId = chat.pinnedMessage.messageId) }
                pinnedDoc.fileId
            }

            val dest = File(context.cacheDir, "cista-index-download.json.gz")
            api.downloadFile(cfg.botToken, fileId, dest)
            val snapshot = IndexCodec.decodeGzip(dest.readBytes())
            dest.delete()

            val summary = mergeSnapshotIntoLocalDb(snapshot)
            configStore.update { it.copy(lastIndexSyncAt = System.currentTimeMillis()) }
            summary
        }

    suspend fun mergeSnapshotIntoLocalDb(snapshot: CloudIndexSnapshot): RestoreSummary {
        val existing = mediaDao.getAllActive()
        val existingById = existing.associateBy { it.id }
        val existingBySha = existing.filter { !it.sha256.isNullOrBlank() }.associateBy { it.sha256!! }

        var restored = 0
        var matchedLocal = 0

        for (cloud in snapshot.items) {
            val localMatch = existingById[cloud.id]
                ?: cloud.sha256?.let { existingBySha[it] }

            val mediaType = runCatching { MediaType.valueOf(cloud.mediaType) }
                .getOrDefault(MediaType.PHOTO)

            val cloudMark = runCatching { DsiMark.valueOf(cloud.dsiMark) }
                .getOrDefault(DsiMark.NONE)
                .let { if (it == DsiMark.NONE && cloud.isFavorite) DsiMark.HEART else it }

            val merged = if (localMatch != null && localMatch.hasLocalCopy) {
                matchedLocal++
                val resolvedMark = if (localMatch.effectiveMark != DsiMark.NONE) localMatch.effectiveMark else cloudMark
                localMatch.copy(
                    sha256 = cloud.sha256 ?: localMatch.sha256,
                    syncState = SyncState.BACKED_UP,
                    telegramMessageId = cloud.telegramMessageId,
                    telegramFileId = cloud.telegramFileId,
                    telegramThumbFileId = cloud.telegramThumbFileId,
                    telegramTopicId = cloud.telegramTopicId,
                    isChunked = cloud.isChunked,
                    chunkCount = cloud.chunkCount,
                    isFavorite = resolvedMark == DsiMark.HEART,
                    dsiMark = resolvedMark,
                    dominantColor = localMatch.dominantColor ?: cloud.dominantColor,
                    aiLabelsCsv = localMatch.aiLabelsCsv.ifBlank { cloud.aiLabelsCsv },
                    tagsCsv = cloud.tagsCsv.ifBlank { localMatch.tagsCsv },
                    metadataJson = cloud.metadataJson ?: localMatch.metadataJson,
                    localHdPreviewPath = localMatch.localHdPreviewPath,
                    verifiedAt = cloud.verifiedAt ?: System.currentTimeMillis()
                )
            } else {
                restored++
                MediaItemEntity(
                    id = cloud.id,
                    localUri = localMatch?.localUri,
                    mediaStoreId = localMatch?.mediaStoreId,
                    fileName = cloud.fileName,
                    mimeType = cloud.mimeType,
                    mediaType = mediaType,
                    sizeBytes = cloud.sizeBytes,
                    width = cloud.width,
                    height = cloud.height,
                    durationMs = cloud.durationMs,
                    dateTaken = cloud.dateTaken,
                    dateAdded = cloud.dateAdded,
                    bucketName = cloud.bucketName,
                    sha256 = cloud.sha256,
                    syncState = if (localMatch?.hasLocalCopy == true) SyncState.BACKED_UP else SyncState.CLOUD_ONLY,
                    telegramMessageId = cloud.telegramMessageId,
                    telegramFileId = cloud.telegramFileId,
                    telegramThumbFileId = cloud.telegramThumbFileId,
                    telegramTopicId = cloud.telegramTopicId,
                    isChunked = cloud.isChunked,
                    chunkCount = cloud.chunkCount,
                    localThumbPath = localMatch?.localThumbPath,
                    localHdPreviewPath = localMatch?.localHdPreviewPath,
                    cachedCloudPath = localMatch?.cachedCloudPath,
                    isFavorite = cloudMark == DsiMark.HEART,
                    dsiMark = cloudMark,
                    dominantColor = cloud.dominantColor,
                    aiLabelsCsv = cloud.aiLabelsCsv,
                    isTrashed = cloud.isTrashed,
                    trashedAt = cloud.trashedAt,
                    tagsCsv = cloud.tagsCsv,
                    metadataJson = cloud.metadataJson,
                    verifiedAt = cloud.verifiedAt
                )
            }

            mediaDao.upsert(merged)
            if (cloud.chunks.isNotEmpty()) {
                chunkDao.upsertAll(
                    cloud.chunks.map { c ->
                        TelegramChunkEntity(
                            mediaId = merged.id,
                            partIndex = c.partIndex,
                            totalParts = c.totalParts,
                            fileId = c.fileId,
                            messageId = c.messageId,
                            sizeBytes = c.sizeBytes,
                            partSha256 = c.partSha256
                        )
                    }
                )
            }
        }

        for (album in snapshot.albums) {
            albumDao.upsertAlbum(VirtualAlbumEntity(album.id, album.name, album.createdAt))
        }
        if (snapshot.albumLinks.isNotEmpty()) {
            albumDao.addMediaToAlbum(snapshot.albumLinks.map { AlbumMediaCrossRef(it.albumId, it.mediaId) })
        }

        return RestoreSummary(
            restoredItems = restored,
            matchedLocalItems = matchedLocal,
            restoredAlbums = snapshot.albums.size
        )
    }
}
