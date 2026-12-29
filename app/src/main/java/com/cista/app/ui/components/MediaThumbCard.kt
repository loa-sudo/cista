package com.cista.app.ui.components

import android.net.Uri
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.cista.app.core.Formatters
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.ui.theme.DsiCloverColor
import com.cista.app.ui.theme.DsiHeartColor
import com.cista.app.ui.theme.DsiStarColor
import com.cista.app.ui.theme.StatusBackedUp
import com.cista.app.ui.theme.StatusCloudOnly
import com.cista.app.ui.theme.StatusError
import com.cista.app.ui.theme.StatusLocal
import com.cista.app.ui.theme.StatusQueued
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaThumbCard(
    item: MediaItemEntity,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRequestCloudThumb: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LaunchedEffect(item.id, item.localUri, item.localThumbPath, item.telegramThumbFileId) {
        if (!item.hasLocalCopy && item.localThumbPath.isNullOrBlank() && !item.telegramThumbFileId.isNullOrBlank()) {
            onRequestCloudThumb()
        }
    }

    val imageModel: Any? = when {
        !item.localUri.isNullOrBlank() -> Uri.parse(item.localUri)
        !item.localThumbPath.isNullOrBlank() -> File(item.localThumbPath)
        !item.cachedCloudPath.isNullOrBlank() -> File(item.cachedCloudPath)
        else -> null
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (isSelected) {
                    Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                } else Modifier
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        if (imageModel != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(imageModel)
                    .apply {
                        if (item.mediaType == MediaType.VIDEO && item.hasLocalCopy) {
                            videoFrameMillis(1000)
                        }
                    }
                    .crossfade(true)
                    .build(),
                contentDescription = item.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.Cloud,
                contentDescription = "Solo en Telegram",
                tint = StatusCloudOnly.copy(alpha = 0.7f),
                modifier = Modifier
                    .size(28.dp)
                    .align(Alignment.Center)
            )
        }

        // Video duration pill (top-left)
        if (item.mediaType == MediaType.VIDEO) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Video",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
                if (item.durationMs > 0L) {
                    Text(
                        text = Formatters.formatDuration(item.durationMs),
                        color = Color.White,
                        fontSize = 10.sp
                    )
                }
            }
        }

        // Nintendo DSi exclusive mark badge (bottom-left)
        val mark = item.effectiveMark
        if (mark != DsiMark.NONE) {
            val (markIcon, markColor) = dsiMarkVisual(mark)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = markIcon,
                    contentDescription = mark.label,
                    tint = markColor,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        // Discrete sync state badge (bottom-right)
        val (badgeIcon, badgeColor, badgeDesc) = syncBadgeInfo(item.syncState)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(badgeColor.copy(alpha = 0.90f))
        ) {
            Icon(
                imageVector = badgeIcon,
                contentDescription = badgeDesc,
                tint = Color.White,
                modifier = Modifier.size(12.dp)
            )
        }

        // Selection overlay (top-right)
        if (selectionMode) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else Color.Black.copy(alpha = 0.45f)
                    )
                    .border(1.5.dp, Color.White, CircleShape)
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Seleccionado",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

fun dsiMarkVisual(mark: DsiMark): Pair<ImageVector, Color> {
    return when (mark) {
        DsiMark.HEART -> Icons.Default.Favorite to DsiHeartColor
        DsiMark.CLOVER -> Icons.Default.Eco to DsiCloverColor
        DsiMark.STAR -> Icons.Default.Star to DsiStarColor
        DsiMark.NONE -> Icons.Default.Favorite to Color.Gray
    }
}

fun syncBadgeInfo(state: SyncState): Triple<ImageVector, Color, String> {
    return when (state) {
        SyncState.LOCAL_ONLY -> Triple(Icons.Default.Smartphone, StatusLocal, "Solo en el teléfono")
        SyncState.QUEUED -> Triple(Icons.Default.Schedule, StatusQueued, "En cola")
        SyncState.UPLOADING -> Triple(Icons.Default.CloudUpload, StatusQueued, "Subiendo")
        SyncState.BACKED_UP -> Triple(Icons.Default.CloudDone, StatusBackedUp, "Respaldado en Telegram")
        SyncState.CLOUD_ONLY -> Triple(Icons.Default.Cloud, StatusCloudOnly, "Solo en Telegram")
        SyncState.DOWNLOADING -> Triple(Icons.Default.CloudDownload, StatusCloudOnly, "Descargando")
        SyncState.FAILED -> Triple(Icons.Default.ErrorOutline, StatusError, "Error al sincronizar")
    }
}

fun syncStateSpanishLabel(state: SyncState): String {
    return when (state) {
        SyncState.LOCAL_ONLY -> "Solo en el teléfono"
        SyncState.QUEUED -> "En cola para subir"
        SyncState.UPLOADING -> "Subiendo a Telegram"
        SyncState.BACKED_UP -> "Respaldado en Telegram"
        SyncState.CLOUD_ONLY -> "Solo en Telegram (en la nube)"
        SyncState.DOWNLOADING -> "Descargando desde Telegram"
        SyncState.FAILED -> "Requiere reintento"
    }
}
