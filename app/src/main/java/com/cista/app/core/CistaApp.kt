package com.cista.app.core

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CistaApp : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()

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
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(true)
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
