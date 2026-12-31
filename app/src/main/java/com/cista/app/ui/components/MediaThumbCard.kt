package com.cista.app.ui.components

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import coil.size.Precision
import com.cista.app.core.Formatters
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.CloudThumbModel
import com.cista.app.data.media.LocalVideoThumbModel
import com.cista.app.ui.theme.CistaMonoTextStyle
import com.cista.app.ui.theme.CistaRadii
import com.cista.app.ui.theme.CistaThemeDefaults
import com.cista.app.ui.theme.DsiCloverColor
import com.cista.app.ui.theme.DsiHeartColor
import com.cista.app.ui.theme.DsiStarColor
import com.cista.app.ui.theme.StatusBackedUp
import com.cista.app.ui.theme.StatusCloudOnly
import com.cista.app.ui.theme.StatusError
import com.cista.app.ui.theme.StatusLocal
import com.cista.app.ui.theme.StatusQueued

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaThumbCard(
    item: MediaItemEntity,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRequestCloudThumb: () -> Unit = {},
    thumbTargetPx: Int = 320,
    preferHdPreview: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val extColors = CistaThemeDefaults.colors
    val shape = remember { RoundedCornerShape(CistaRadii.thumb) }

    val hasCloudSource = !item.localThumbPath.isNullOrBlank() ||
        !item.localHdPreviewPath.isNullOrBlank() ||
        !item.telegramThumbFileId.isNullOrBlank()

    val imageRequest = remember(
        item.id,
        item.localUri,
        item.localThumbPath,
        item.localHdPreviewPath,
        item.telegramThumbFileId,
        item.hasLocalCopy,
        item.mediaType,
        thumbTargetPx,
        preferHdPreview
    ) {
        val dataModel: Any? = when {
            item.hasLocalCopy && !item.localUri.isNullOrBlank() -> {
                val parsedUri = Uri.parse(item.localUri)
                if (item.mediaType == MediaType.VIDEO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    LocalVideoThumbModel(uri = parsedUri, defaultSizePx = thumbTargetPx)
                } else {
                    parsedUri
                }
            }
            hasCloudSource -> CloudThumbModel(
                mediaId = item.id,
                localThumbPath = item.localThumbPath,
                localHdPreviewPath = item.localHdPreviewPath,
                telegramThumbFileId = item.telegramThumbFileId,
                preferHd = preferHdPreview
            )
            !item.cachedCloudPath.isNullOrBlank() -> item.cachedCloudPath
            else -> null
        }

        dataModel?.let { model ->
            ImageRequest.Builder(context)
                .data(model)
                .size(thumbTargetPx, thumbTargetPx)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .apply {
                    if (item.mediaType == MediaType.VIDEO && model is Uri) {
                        videoFrameMillis(1000)
                    }
                }
                .build()
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (isSelected) {
                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = item.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Cloud,
                contentDescription = "Solo en Telegram",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(28.dp)
                    .align(Alignment.Center)
            )
        }

        // Video duration pill (top-left) — readable >= 12.sp tabular numerals
        if (item.mediaType == MediaType.VIDEO) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(extColors.scrim)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Video",
                    tint = extColors.onScrim,
                    modifier = Modifier.size(13.dp)
                )
                if (item.durationMs > 0L) {
                    Text(
                        text = Formatters.formatDuration(item.durationMs),
                        style = CistaMonoTextStyle.copy(
                            color = extColors.onScrim,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 13.sp
                        )
                    )
                }
            }
        }

        // Nintendo DSi exclusive mark badge (bottom-left) — bespoke vector icon
        val mark = item.effectiveMark
        if (mark != DsiMark.NONE) {
            val (markIcon, markColor) = dsiMarkVisual(mark, extColors.isDark)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(extColors.scrim)
            ) {
                Icon(
                    imageVector = markIcon,
                    contentDescription = mark.label,
                    tint = markColor,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // Decluttered sync badge: keep quiet on LOCAL_ONLY items so photography leads
        if (item.syncState != SyncState.LOCAL_ONLY) {
            val (badgeIcon, badgeColor, badgeDesc) = syncBadgeInfo(item.syncState)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            ) {
                Icon(
                    imageVector = badgeIcon,
                    contentDescription = badgeDesc,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        // Selection overlay (top-right)
        if (selectionMode) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else extColors.scrim
                    )
                    .border(1.5.dp, Color.White, CircleShape)
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Seleccionado",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

fun dsiMarkVisual(mark: DsiMark, darkTheme: Boolean = false): Pair<ImageVector, Color> {
    return when (mark) {
        DsiMark.HEART -> Icons.Rounded.Favorite to if (darkTheme) Color(0xFFFF7A96) else DsiHeartColor
        DsiMark.CLOVER -> CistaIcons.CloverFilled to if (darkTheme) Color(0xFF63D999) else DsiCloverColor
        DsiMark.STAR -> Icons.Rounded.Star to if (darkTheme) Color(0xFFFFC95C) else DsiStarColor
        DsiMark.NONE -> Icons.Rounded.Favorite to Color.Gray
    }
}

fun syncBadgeInfo(state: SyncState): Triple<ImageVector, Color, String> {
    return when (state) {
        SyncState.LOCAL_ONLY -> Triple(Icons.Rounded.Smartphone, StatusLocal, "Solo en el teléfono")
        SyncState.QUEUED -> Triple(Icons.Rounded.Schedule, StatusQueued, "En cola")
        SyncState.UPLOADING -> Triple(Icons.Rounded.CloudUpload, StatusQueued, "Subiendo")
        SyncState.BACKED_UP -> Triple(Icons.Rounded.CloudDone, StatusBackedUp, "Respaldado en Telegram")
        SyncState.CLOUD_ONLY -> Triple(Icons.Rounded.Cloud, StatusCloudOnly, "Solo en Telegram")
        SyncState.DOWNLOADING -> Triple(Icons.Rounded.CloudDownload, StatusCloudOnly, "Descargando")
        SyncState.FAILED -> Triple(Icons.Rounded.ErrorOutline, StatusError, "Error al sincronizar")
    }
}

fun syncStateSpanishLabel(state: SyncState): String {
    return when (state) {
        SyncState.LOCAL_ONLY -> "Solo en el teléfono"
        SyncState.QUEUED -> "En cola para subir"
        SyncState.UPLOADING -> "Subiendo a Telegram"
        SyncState.BACKED_UP -> "Respaldado en Telegram"
        SyncState.CLOUD_ONLY -> "Solo en Telegram (vista previa)"
        SyncState.DOWNLOADING -> "Descargando desde Telegram"
        SyncState.FAILED -> "Requiere reintento"
    }
}
