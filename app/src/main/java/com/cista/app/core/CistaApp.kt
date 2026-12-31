package com.cista.app.core

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.cista.app.BuildConfig
import com.cista.app.data.media.CloudMediaThumbFetcher
import com.cista.app.data.media.LocalVideoThumbFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class CistaApp : Application(), ImageLoaderFactory, Configuration.Provider {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.ERROR)
            .build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()

        // Warm up encrypted Telegram credentials strictly off the Main Thread
        appScope.launch {
            container.configStore.awaitSecretsLoaded()
        }

        // Clean up expired Trash entries (> 30 days) lazily on launch (hiding from local index)
        appScope.launch {
            val thirtyDaysAgo = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
            val expired = container.database.mediaDao().getExpiredTrash(thirtyDaysAgo)
            if (expired.isNotEmpty()) {
                container.database.mediaDao().deleteByIds(expired.map { it.id })
            }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(
                    CloudMediaThumbFetcher.Factory(
                        api = container.telegramApi,
                        configStore = container.configStore,
                        mediaDao = container.database.mediaDao(),
                        previewStorage = container.previewStorage
                    )
                )
                add(LocalVideoThumbFetcher.Factory(this@CistaApp))
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_image_cache"))
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(false)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_TRANSFERS,
                "Respaldos y descargas por lotes",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Muestra el progreso de los lotes de fotos y videos con Telegram."
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_TRANSFERS = "cista_batch_transfers"
    }
}
