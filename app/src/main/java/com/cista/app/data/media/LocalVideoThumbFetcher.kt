package com.cista.app.data.media

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.compose.runtime.Immutable
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.pxOrElse

/**
 * Immutable Coil request model for fast local video thumbnails using OS-cached
 * ContentResolver.loadThumbnail on Android 10+ (API 29+).
 */
@Immutable
data class LocalVideoThumbModel(
    val uri: Uri,
    val defaultSizePx: Int = 320
)

class LocalVideoThumbFetcher(
    private val context: Context,
    private val data: LocalVideoThumbModel,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val targetW = options.size.width.pxOrElse { data.defaultSizePx }.coerceIn(96, 1024)
        val targetH = options.size.height.pxOrElse { data.defaultSizePx }.coerceIn(96, 1024)
        val bitmap = runCatching {
            context.contentResolver.loadThumbnail(data.uri, Size(targetW, targetH), null)
        }.getOrNull() ?: return null
        return DrawableResult(
            drawable = BitmapDrawable(context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<LocalVideoThumbModel> {
        private val appContext = context.applicationContext
        override fun create(
            data: LocalVideoThumbModel,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = LocalVideoThumbFetcher(appContext, data, options)
    }
}
