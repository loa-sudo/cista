package com.cista.app.ui.albums

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.cista.app.core.Formatters
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.media.CloudThumbModel
import com.cista.app.data.media.LocalVideoThumbModel
import com.cista.app.domain.TrashDeletionScope
import com.cista.app.ui.AlbumBackupTarget
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.QuickGalleryChip
import com.cista.app.ui.components.CistaIcons
import com.cista.app.ui.components.PrintedPhotoFrame
import com.cista.app.ui.theme.CistaRadii
import com.cista.app.ui.theme.CistaThemeDefaults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(
    viewModel: CistaViewModel,
    onRequestFreeSpace: (List<MediaItemEntity>) -> Unit,
    modifier: Modifier = Modifier
) {
    val deviceAlbums by viewModel.deviceAlbums.collectAsStateWithLifecycle()
    val virtualAlbumSummaries by viewModel.virtualAlbumSummaries.collectAsStateWithLifecycle()
    val mediaById by viewModel.mediaByIdMap.collectAsStateWithLifecycle()
    val trashed by viewModel.trashedMedia.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()

    var showCreateDialog by remember { mutableStateOf(false) }
    var newAlbumName by remember { mutableStateOf("") }
    var backupTarget by remember { mutableStateOf<AlbumBackupTarget?>(null) }
    var albumToDelete by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showTrashSheet by remember { mutableStateOf(false) }
    var showEmptyTrashScopeDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Editorial Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Álbumes",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${deviceAlbums.size} carpetas · ${virtualAlbumSummaries.size} colecciones",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(CistaRadii.pill),
                color = MaterialTheme.colorScheme.primaryContainer,
                onClick = { showCreateDialog = true }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Nueva",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Vector-only quick-filter capsule strip
        val ext = CistaThemeDefaults.colors
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            item {
                QuickAlbumCapsule(
                    icon = Icons.Rounded.Favorite,
                    iconTint = ext.dsiHeart,
                    label = "Corazón",
                    onClick = { viewModel.applyQuickFilterAndOpenGallery(QuickGalleryChip.HEART) }
                )
            }
            item {
                QuickAlbumCapsule(
                    icon = CistaIcons.CloverFilled,
                    iconTint = ext.dsiClover,
                    label = "Trébol",
                    onClick = { viewModel.applyQuickFilterAndOpenGallery(QuickGalleryChip.CLOVER) }
                )
            }
            item {
                QuickAlbumCapsule(
                    icon = Icons.Rounded.Star,
                    iconTint = ext.dsiStar,
                    label = "Estrella",
                    onClick = { viewModel.applyQuickFilterAndOpenGallery(QuickGalleryChip.STAR) }
                )
            }
            item {
                QuickAlbumCapsule(
                    icon = Icons.Rounded.Videocam,
                    iconTint = MaterialTheme.colorScheme.primary,
                    label = "Videos",
                    onClick = { viewModel.applyQuickFilterAndOpenGallery(QuickGalleryChip.VIDEOS) }
                )
            }
            item {
                QuickAlbumCapsule(
                    icon = Icons.Rounded.CloudOff,
                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "Solo nube",
                    onClick = { viewModel.applyQuickFilterAndOpenGallery(QuickGalleryChip.CLOUD_ONLY) }
                )
            }
            item {
                QuickAlbumCapsule(
                    icon = Icons.Rounded.DeleteOutline,
                    iconTint = if (trashed.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = if (trashed.isNotEmpty()) "Papelera (${trashed.size})" else "Papelera",
                    onClick = { showTrashSheet = true }
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 158.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (virtualAlbumSummaries.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "Colecciones",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(
                    items = virtualAlbumSummaries,
                    key = { "virtual_${it.albumId}" },
                    contentType = { "album_cover" }
                ) { album ->
                    val cover = album.coverMediaId?.let { mediaById[it] }
                    PrintedAlbumCoverCard(
                        title = album.name,
                        itemCount = album.itemCount,
                        backedUpCount = album.backedUpCount,
                        totalBytes = album.totalBytes,
                        coverItem = cover,
                        isVirtual = true,
                        onOpen = { viewModel.openVirtualAlbum(album.albumId, album.name) },
                        onBackupAlbum = {
                            val target = viewModel.buildAlbumBackupTarget(
                                title = album.name,
                                virtualAlbumId = album.albumId
                            )
                            if (target.pendingItems.isEmpty()) {
                                viewModel.showMessage("Esta colección ya está respaldada en Telegram.")
                            } else {
                                backupTarget = target
                            }
                        },
                        onFreeSpaceAlbum = {
                            val freeable = viewModel.getFreeableItemsForAlbum(virtualAlbumId = album.albumId)
                            if (freeable.isEmpty()) {
                                viewModel.showMessage("No hay copias locales verificadas para liberar en este álbum.")
                            } else {
                                onRequestFreeSpace(freeable)
                            }
                        },
                        onDeleteVirtual = {
                            albumToDelete = album.albumId to album.name
                        }
                    )
                }
            }

            if (deviceAlbums.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "Carpetas del dispositivo",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = if (virtualAlbumSummaries.isNotEmpty()) 8.dp else 4.dp)
                    )
                }
                items(
                    items = deviceAlbums,
                    key = { "device_${it.bucketName}" },
                    contentType = { "album_cover" }
                ) { folder ->
                    val cover = mediaById[folder.coverMediaId]
                    PrintedAlbumCoverCard(
                        title = folder.bucketName,
                        itemCount = folder.itemCount,
                        backedUpCount = folder.backedUpCount,
                        totalBytes = folder.totalBytes,
                        coverItem = cover,
                        isVirtual = false,
                        onOpen = { viewModel.openDeviceAlbum(folder.bucketName) },
                        onBackupAlbum = {
                            val target = viewModel.buildAlbumBackupTarget(
                                title = folder.bucketName,
                                bucketName = folder.bucketName
                            )
                            if (target.pendingItems.isEmpty()) {
                                viewModel.showMessage("La carpeta \"${folder.bucketName}\" ya está respaldada.")
                            } else {
                                backupTarget = target
                            }
                        },
                        onFreeSpaceAlbum = {
                            val freeable = viewModel.getFreeableItemsForAlbum(bucketName = folder.bucketName)
                            if (freeable.isEmpty()) {
                                viewModel.showMessage("No hay copias locales verificadas para liberar en \"${folder.bucketName}\".")
                            } else {
                                onRequestFreeSpace(freeable)
                            }
                        },
                        onDeleteVirtual = null
                    )
                }
            } else if (virtualAlbumSummaries.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Aún no hay álbumes disponibles",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Concede acceso a tus fotos o crea una colección.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Nueva colección") },
            text = {
                OutlinedTextField(
                    value = newAlbumName,
                    onValueChange = { newAlbumName = it },
                    label = { Text("Nombre") },
                    placeholder = { Text("Ej. Viaje a Mérida 2026") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createVirtualAlbum(newAlbumName)
                        newAlbumName = ""
                        showCreateDialog = false
                    },
                    enabled = newAlbumName.trim().isNotEmpty()
                ) {
                    Text("Crear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancelar") }
            }
        )
    }

    backupTarget?.let { target ->
        AlbumBackupConfirmSheet(
            target = target,
            defaultWifiOnly = config.autoBackupWifiOnly,
            defaultChargingOnly = config.autoBackupChargingOnly,
            onDismiss = { backupTarget = null },
            onConfirmFullAlbum = { wifiOnly, chargingOnly ->
                backupTarget = null
                viewModel.startFullAlbumBackupSession(
                    title = target.title,
                    bucketName = target.bucketName,
                    virtualAlbumId = target.virtualAlbumId,
                    wifiOnly = wifiOnly,
                    chargingOnly = chargingOnly
                )
            },
            onConfirmSingleBatch = { wifiOnly, chargingOnly ->
                backupTarget = null
                viewModel.startSingleBatchAlbumBackup(
                    title = target.title,
                    bucketName = target.bucketName,
                    virtualAlbumId = target.virtualAlbumId,
                    wifiOnly = wifiOnly,
                    chargingOnly = chargingOnly
                )
            }
        )
    }

    albumToDelete?.let { (albumId, name) ->
        AlertDialog(
            onDismissRequest = { albumToDelete = null },
            title = { Text("¿Eliminar colección \"$name\"?") },
            text = { Text("Solo se elimina la colección virtual. Tus fotos y videos seguirán intactos en el teléfono y en Telegram.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteVirtualAlbum(albumId)
                        albumToDelete = null
                    }
                ) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { albumToDelete = null }) { Text("Cancelar") }
            }
        )
    }

    if (showTrashSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTrashSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Papelera de Cista. (30 días)", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Los elementos aquí permanecen ocultos 30 días sin tocar Telegram hasta que decidas vaciarlos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (trashed.isEmpty()) {
                    Text(
                        "La papelera está vacía.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.restoreFromTrash(trashed.map { it.id })
                                showTrashSheet = false
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestoreFromTrash,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurar todo")
                        }
                        Button(
                            onClick = { showEmptyTrashScopeDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Vaciar (${trashed.size})")
                        }
                    }

                    trashed.take(15).forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.fileName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = Formatters.formatBytes(item.sizeBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { viewModel.restoreFromTrash(listOf(item.id)) }) {
                                Text("Restaurar")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEmptyTrashScopeDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashScopeDialog = false },
            title = { Text("¿Dónde deseas eliminar estos ${trashed.size} elementos?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Elige con seguridad si quieres borrar solo la copia de este teléfono, solo el respaldo en Telegram o ambos.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(
                        onClick = {
                            viewModel.deleteFromTrashPermanently(trashed, TrashDeletionScope.DEVICE_ONLY)
                            showEmptyTrashScopeDialog = false
                            showTrashSheet = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Solo del teléfono (conservar en Telegram)") }
                    OutlinedButton(
                        onClick = {
                            viewModel.deleteFromTrashPermanently(trashed, TrashDeletionScope.TELEGRAM_ONLY)
                            showEmptyTrashScopeDialog = false
                            showTrashSheet = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Solo de Telegram (conservar en teléfono)") }
                    Button(
                        onClick = {
                            viewModel.deleteFromTrashPermanently(trashed, TrashDeletionScope.BOTH)
                            showEmptyTrashScopeDialog = false
                            showTrashSheet = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Eliminar de ambos lugares") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showEmptyTrashScopeDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun QuickAlbumCapsule(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = false,
        onClick = onClick,
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        },
        shape = RoundedCornerShape(CistaRadii.pill)
    )
}

@Composable
private fun PrintedAlbumCoverCard(
    title: String,
    itemCount: Int,
    backedUpCount: Int,
    totalBytes: Long,
    coverItem: MediaItemEntity?,
    isVirtual: Boolean,
    onOpen: () -> Unit,
    onBackupAlbum: () -> Unit,
    onFreeSpaceAlbum: () -> Unit,
    onDeleteVirtual: (() -> Unit)?
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
    val progress = if (itemCount > 0) (backedUpCount.toFloat() / itemCount.toFloat()).coerceIn(0f, 1f) else 0f
    val fullyBackedUp = itemCount > 0 && backedUpCount >= itemCount

    val coverRequest = remember(
        coverItem?.id,
        coverItem?.localUri,
        coverItem?.localThumbPath,
        coverItem?.localHdPreviewPath,
        coverItem?.telegramThumbFileId,
        coverItem?.hasLocalCopy,
        coverItem?.mediaType
    ) {
        if (coverItem == null) return@remember null
        val model: Any? = when {
            coverItem.hasLocalCopy && !coverItem.localUri.isNullOrBlank() -> {
                val uri = Uri.parse(coverItem.localUri)
                if (coverItem.mediaType == MediaType.VIDEO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    LocalVideoThumbModel(uri, defaultSizePx = 420)
                } else uri
            }
            !coverItem.localThumbPath.isNullOrBlank() ||
                !coverItem.localHdPreviewPath.isNullOrBlank() ||
                !coverItem.telegramThumbFileId.isNullOrBlank() -> CloudThumbModel(
                mediaId = coverItem.id,
                localThumbPath = coverItem.localThumbPath,
                localHdPreviewPath = coverItem.localHdPreviewPath,
                telegramThumbFileId = coverItem.telegramThumbFileId,
                preferHd = false
            )
            else -> null
        }
        model?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(420, 420)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .build()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        PrintedPhotoFrame(
            mattePadding = 6.dp,
            cornerRadius = 12.dp,
            elevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.08f)
            ) {
                if (coverRequest != null) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isVirtual) Icons.Rounded.PhotoLibrary else Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                // Subtle top-right overflow trigger
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(CistaRadii.pill),
                        color = CistaThemeDefaults.colors.scrim,
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Opciones de $title",
                                tint = CistaThemeDefaults.colors.onScrim,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Respaldar álbum") },
                            leadingIcon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onBackupAlbum()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Liberar espacio de este álbum") },
                            leadingIcon = { Icon(Icons.Rounded.CloudDone, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onFreeSpaceAlbum()
                            }
                        )
                        if (onDeleteVirtual != null) {
                            DropdownMenuItem(
                                text = { Text("Eliminar colección", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteVirtual()
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$itemCount · ${Formatters.formatBytes(totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (!fullyBackedUp && itemCount > 0) {
                IconButton(
                    onClick = onBackupAlbum,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudUpload,
                        contentDescription = "Respaldar $title",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else if (fullyBackedUp) {
                Icon(
                    imageVector = Icons.Rounded.CloudDone,
                    contentDescription = "Respaldado completo",
                    tint = CistaThemeDefaults.colors.statusBackedUpFg,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(18.dp)
                )
            }
        }

        if (itemCount > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(CistaRadii.pill)),
                color = if (fullyBackedUp) CistaThemeDefaults.colors.statusBackedUpFg else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}
