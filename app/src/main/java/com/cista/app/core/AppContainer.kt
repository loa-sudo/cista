package com.cista.app.core

import android.content.Context
import com.cista.app.data.local.CistaDatabase
import com.cista.app.data.local.SecureConfigStore
import com.cista.app.data.media.MediaMetadataExtractor
import com.cista.app.data.media.MediaStoreScanner
import com.cista.app.data.media.OnDemandVisualAnalyzer
import com.cista.app.data.media.PreviewStorageManager
import com.cista.app.data.media.ThumbnailGenerator
import com.cista.app.data.telegram.IndexSyncManager
import com.cista.app.data.telegram.TelegramBotApiClient
import com.cista.app.domain.MediaTransferEngine
import com.cista.app.domain.batch.BatchManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: CistaDatabase by lazy { CistaDatabase.build(appContext) }
    val configStore: SecureConfigStore by lazy { SecureConfigStore(appContext) }
    val telegramApi: TelegramBotApiClient by lazy { TelegramBotApiClient() }
    val previewStorage: PreviewStorageManager by lazy { PreviewStorageManager(appContext) }
    val metadataExtractor: MediaMetadataExtractor by lazy { MediaMetadataExtractor(appContext) }
    val thumbnailGenerator: ThumbnailGenerator by lazy { ThumbnailGenerator(appContext, previewStorage) }
    val scanner: MediaStoreScanner by lazy { MediaStoreScanner(appContext, database.mediaDao()) }
    val visualAnalyzer: OnDemandVisualAnalyzer by lazy {
        OnDemandVisualAnalyzer(appContext, database.mediaDao())
    }

    val transferEngine: MediaTransferEngine by lazy {
        MediaTransferEngine(
            context = appContext,
            api = telegramApi,
            configStore = configStore,
            mediaDao = database.mediaDao(),
            chunkDao = database.chunkDao(),
            metadataExtractor = metadataExtractor,
            thumbnailGenerator = thumbnailGenerator,
            previewStorage = previewStorage,
            scanner = scanner
        )
    }

    val indexSyncManager: IndexSyncManager by lazy {
        IndexSyncManager(
            context = appContext,
            api = telegramApi,
            configStore = configStore,
            mediaDao = database.mediaDao(),
            chunkDao = database.chunkDao(),
            albumDao = database.albumDao()
        )
    }

    val batchManager: BatchManager by lazy {
        BatchManager(
            context = appContext,
            batchDao = database.batchDao(),
            batchSessionDao = database.batchSessionDao(),
            mediaDao = database.mediaDao()
        )
    }
}
