package com.cista.app.data.media

import androidx.compose.runtime.Immutable
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.cista.app.data.local.MediaDao
import com.cista.app.data.local.SecureConfigStore
import com.cista.app.data.telegram.TelegramBotApiClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okio.buffer
import okio.source
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Immutable Coil request model for cloud-only (or preview-preferred) media.
 * Checks persistent HD WebP -> 320px JPEG on disk first, and automatically re-downloads
 * the lightweight Telegram thumbnail when a file is missing or was evicted.
 */
@Immutable
data class CloudThumbModel(
    val mediaId: String,
    val localThumbPath: String?,
    val localHdPreviewPath: String?,
    val telegramThumbFileId: String?,
    val preferHd: Boolean = false
)

class CloudMediaThumbFetcher(
    private val data: CloudThumbModel,
    private val api: TelegramBotApiClient,
    private val configStore: SecureConfigStore,
    private val mediaDao: MediaDao,
    private val previewStorage: PreviewStorageManager,
    private val semaphore: Semaphore,
    private val inFlight: ConcurrentHashMap<String, Deferred<File?>>,
    private val fetchScope: CoroutineScope
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val localHit = findExistingLocalPreview()
        if (localHit != null) {
            previewStorage.touch(localHit)
            val mime = if (localHit.extension.equals("webp", ignoreCase = true)) "image/webp" else "image/jpeg"
            return SourceResult(
                source = ImageSource(localHit.source().buffer(), previewStorage.thumbsDir),
                mimeType = mime,
                dataSource = DataSource.DISK
            )
        }

        val thumbFileId = data.telegramThumbFileId ?: return null
        val downloaded = downloadDeduplicated(data.mediaId, thumbFileId) ?: return null
        if (!downloaded.isFile || downloaded.length() <= 0L) return null
        return SourceResult(
            source = ImageSource(downloaded.source().buffer(), previewStorage.thumbsDir),
            mimeType = "image/jpeg",
            dataSource = DataSource.NETWORK
        )
    }

    private fun findExistingLocalPreview(): File? {
        val candidates = if (data.preferHd) {
            listOfNotNull(data.localHdPreviewPath, data.localThumbPath)
        } else {
            listOfNotNull(data.localThumbPath, data.localHdPreviewPath)
        }
        for (path in candidates) {
            val file = File(path)
            if (file.isFile && file.length() > 0L) {
                return file
            }
        }
        // Fallback to deterministic storage path if DB path went stale
        val deterministicHd = previewStorage.hdPreviewFileFor(data.mediaId)
        val deterministicThumb = previewStorage.thumbFileFor(data.mediaId)
        return when {
            data.preferHd && deterministicHd.isFile && deterministicHd.length() > 0L -> deterministicHd
            deterministicThumb.isFile && deterministicThumb.length() > 0L -> deterministicThumb
            deterministicHd.isFile && deterministicHd.length() > 0L -> deterministicHd
            else -> null
        }
    }

    private suspend fun downloadDeduplicated(mediaId: String, thumbFileId: String): File? {
        val existing = inFlight[mediaId]
        if (existing != null) return existing.await()

        val deferred = CompletableDeferred<File?>()
        val winner = inFlight.putIfAbsent(mediaId, deferred)
        if (winner != null) return winner.await()

        fetchScope.launch {
            try {
                val file = semaphore.withPermit {
                    val dest = previewStorage.thumbFileFor(mediaId)
                    if (dest.isFile && dest.length() > 0L) {
                        dest
                    } else {
                        val cfg = configStore.awaitSecretsLoaded()
                        if (!cfg.isConfigured) return@withPermit null
                        runCatching {
                            api.downloadFile(cfg.botToken, thumbFileId, dest)
                            mediaDao.updateLocalThumbPath(mediaId, dest.absolutePath)
                            dest
                        }.getOrNull()
                    }
                }
                deferred.complete(file)
            } catch (_: Throwable) {
                deferred.complete(null)
            } finally {
                inFlight.remove(mediaId)
            }
        }
        return deferred.await()
    }

    class Factory(
        private val api: TelegramBotApiClient,
        private val configStore: SecureConfigStore,
        private val mediaDao: MediaDao,
        private val previewStorage: PreviewStorageManager
    ) : Fetcher.Factory<CloudThumbModel> {
        private val semaphore = Semaphore(4)
        private val inFlight = ConcurrentHashMap<String, Deferred<File?>>()
        private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        override fun create(
            data: CloudThumbModel,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher {
            return CloudMediaThumbFetcher(
                data = data,
                api = api,
                configStore = configStore,
                mediaDao = mediaDao,
                previewStorage = previewStorage,
                semaphore = semaphore,
                inFlight = inFlight,
                fetchScope = fetchScope
            )
        }
    }
}
