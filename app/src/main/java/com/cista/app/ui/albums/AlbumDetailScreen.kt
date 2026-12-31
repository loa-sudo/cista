package com.cista.app.ui.albums

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.cista.app.core.Formatters
import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.CloudThumbModel
import com.cista.app.data.media.LocalVideoThumbModel
import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.AlbumStripSlot
import com.cista.app.ui.ActiveAlbumScope
import com.cista.app.ui.AlbumBackupTarget
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.ViewerTransferState
import com.cista.app.ui.components.ArchivalStageBackground
import com.cista.app.ui.components.CistaIcons
import com.cista.app.ui.components.FilmTimestampRibbon
import com.cista.app.ui.components.MediaThumbCard
import com.cista.app.ui.components.PrintedPhotoFrame
import com.cista.app.ui.theme.CistaMonoTextStyle
import com.cista.app.ui.theme.CistaMotion
import com.cista.app.ui.theme.CistaRadii
import com.cista.app.ui.theme.CistaThemeDefaults
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun AlbumDetailScreen(
    scope: ActiveAlbumScope,
    viewModel: CistaViewModel,
    onBack: () -> Unit,
    onOpenViewer: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val items by viewModel.albumDetailItems.collectAsStateWithLifecycle()
    val stripSlots by viewModel.albumStripSlots.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val transferMap by viewModel.viewerTransferByMediaId.collectAsStateWithLifecycle()

    var viewMode by remember(scope) { mutableStateOf(config.albumDefaultViewMode) }
    var selectedMediaIndex by remember(scope) { mutableIntStateOf(0) }
    var isSlideshowPlaying by remember(scope) { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf<AlbumBackupTarget?>(null) }
    var itemToDelete by remember { mutableStateOf<MediaItemEntity?>(null) }
    var pinchAccum by remember { mutableFloatStateOf(1f) }

    // Clamp selected index when items change
    val safeIndex = if (items.isEmpty()) 0 else selectedMediaIndex.coerceIn(0, items.lastIndex)
    val selectedItem = items.getOrNull(safeIndex)

    BackHandler(enabled = true) {
        if (isSlideshowPlaying) {
            isSlideshowPlaying = false
        } else {
            onBack()
        }
    }

    // Presentación 3s slideshow
    LaunchedEffect(isSlideshowPlaying, items.size) {
        if (!isSlideshowPlaying || items.isEmpty()) return@LaunchedEffect
        while (isSlideshowPlaying) {
            delay(CistaMotion.SLIDESHOW_INTERVAL_MS)
            selectedMediaIndex = if (selectedMediaIndex >= items.lastIndex) 0 else selectedMediaIndex + 1
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Editorial top bar with Mesa ↔ Cuadrícula toggle & Respaldar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Volver a álbumes"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = scope.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (items.isEmpty()) "0 elementos"
                        else "${safeIndex + 1} / ${items.size} elementos",
                        style = CistaMonoTextStyle.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    )
                }
                IconButton(
                    onClick = {
                        val bucket = (scope as? ActiveAlbumScope.DeviceFolder)?.bucketName
                        val vId = (scope as? ActiveAlbumScope.VirtualAlbum)?.albumId
                        val target = viewModel.buildAlbumBackupTarget(
                            title = scope.title,
                            bucketName = bucket,
                            virtualAlbumId = vId
                        )
                        if (target.pendingItems.isEmpty()) {
                            viewModel.showMessage("Todo el álbum ya está respaldado en Telegram.")
                        } else {
                            showBackupSheet = target
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudUpload,
                        contentDescription = "Respaldar álbum completo",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = {
                        val next = if (viewMode == AlbumViewMode.MESA) AlbumViewMode.GRID else AlbumViewMode.MESA
                        viewMode = next
                        viewModel.setAlbumDefaultViewMode(next)
                    }
                ) {
                    Icon(
                        imageVector = if (viewMode == AlbumViewMode.MESA) Icons.Rounded.GridView else Icons.Rounded.ViewCarousel,
                        contentDescription = if (viewMode == AlbumViewMode.MESA) "Cambiar a cuadrícula" else "Cambiar a Modo Mesa"
                    )
                }
            }
        }

        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Este álbum no tiene fotos ni videos todavía.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (viewMode == AlbumViewMode.GRID) {
            // Pinch-zoomable Cuadrícula mode
            val cols = config.gridColumns
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(cols) {
                        awaitEachGesture {
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } >= 2) {
                                    pinchAccum *= event.calculateZoom()
                                    if (pinchAccum > 1.24f) {
                                        viewModel.setGridColumns(cols - 1)
                                        pinchAccum = 1f
                                    } else if (pinchAccum < 0.8f) {
                                        viewModel.setGridColumns(cols + 1)
                                        pinchAccum = 1f
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                            pinchAccum = 1f
                        }
                    }
            ) {
                items(
                    items = items,
                    key = { it.id },
                    contentType = { "album_grid_thumb" }
                ) { media ->
                    MediaThumbCard(
                        item = media,
                        isSelected = false,
                        selectionMode = false,
                        onClick = { onOpenViewer(media.id) },
                        onLongClick = {
                            val idx = items.indexOfFirst { it.id == media.id }
                            if (idx >= 0) {
                                selectedMediaIndex = idx
                                viewMode = AlbumViewMode.MESA
                            }
                        }
                    )
                }
            }
        } else {
            // DSi-inspired Modo Mesa
            val currentItem = selectedItem!!
            val currentTransfer = transferMap[currentItem.id] ?: ViewerTransferState()

            ArchivalStageBackground(
                enabled = config.mesaBackdropTextureEnabled,
                modifier = Modifier.fillMaxSize()
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isLandscapeTwoPane = maxWidth >= 600.dp

                    if (isLandscapeTwoPane) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Left pane: framed hero photo + timestamp ribbon
                            Box(
                                modifier = Modifier
                                    .weight(1.15f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center
                            ) {
                                HeroStagePrint(
                                    item = currentItem,
                                    onClick = { onOpenViewer(currentItem.id) }
                                )
                            }
                            // Right pane: capsule + strip + scrubber + actions
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                DsiActionCapsule(
                                    item = currentItem,
                                    transfer = currentTransfer,
                                    onToggleMark = { mark -> viewModel.toggleDsiMark(currentItem, mark) },
                                    onTelegramAction = {
                                        handleSmartTelegramAction(currentItem, viewModel)
                                    }
                                )
                                AlbumFilmstripRow(
                                    slots = stripSlots,
                                    selectedMediaIndex = safeIndex,
                                    onSelectMediaIndex = { idx ->
                                        isSlideshowPlaying = false
                                        selectedMediaIndex = idx
                                    }
                                )
                                ScrubberAndArrowBar(
                                    currentIndex = safeIndex,
                                    totalCount = items.size,
                                    onIndexChange = { idx ->
                                        isSlideshowPlaying = false
                                        selectedMediaIndex = idx
                                    }
                                )
                                MesaBottomActionBar(
                                    isSlideshowPlaying = isSlideshowPlaying,
                                    onToggleSlideshow = { isSlideshowPlaying = !isSlideshowPlaying },
                                    onShare = { shareMediaItem(context, currentItem, viewModel) },
                                    onDelete = { itemToDelete = currentItem }
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 12.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Hero print stage
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                HeroStagePrint(
                                    item = currentItem,
                                    onClick = { onOpenViewer(currentItem.id) }
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Caret-pointed 4-button tactile capsule
                            DsiActionCapsule(
                                item = currentItem,
                                transfer = currentTransfer,
                                onToggleMark = { mark -> viewModel.toggleDsiMark(currentItem, mark) },
                                onTelegramAction = {
                                    handleSmartTelegramAction(currentItem, viewModel)
                                }
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // Horizontal snapping filmstrip with inline dark Date Milestones
                            AlbumFilmstripRow(
                                slots = stripSlots,
                                selectedMediaIndex = safeIndex,
                                onSelectMediaIndex = { idx ->
                                    isSlideshowPlaying = false
                                    selectedMediaIndex = idx
                                }
                            )

                            // Scrubber flanked by 48dp arrows
                            ScrubberAndArrowBar(
                                currentIndex = safeIndex,
                                totalCount = items.size,
                                onIndexChange = { idx ->
                                    isSlideshowPlaying = false
                                    selectedMediaIndex = idx
                                },
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )

                            // Bottom editorial bar (Presentación / Compartir / Eliminar)
                            MesaBottomActionBar(
                                isSlideshowPlaying = isSlideshowPlaying,
                                onToggleSlideshow = { isSlideshowPlaying = !isSlideshowPlaying },
                                onShare = { shareMediaItem(context, currentItem, viewModel) },
                                onDelete = { itemToDelete = currentItem },
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    showBackupSheet?.let { target ->
        AlbumBackupConfirmSheet(
            target = target,
            defaultWifiOnly = config.autoBackupWifiOnly,
            defaultChargingOnly = config.autoBackupChargingOnly,
            onDismiss = { showBackupSheet = null },
            onConfirmFullAlbum = { wifiOnly, chargingOnly ->
                showBackupSheet = null
                viewModel.startFullAlbumBackupSession(
                    title = target.title,
                    bucketName = target.bucketName,
                    virtualAlbumId = target.virtualAlbumId,
                    wifiOnly = wifiOnly,
                    chargingOnly = chargingOnly
                )
            },
            onConfirmSingleBatch = { wifiOnly, chargingOnly ->
                showBackupSheet = null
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

    itemToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("¿Mover a la Papelera?") },
            text = { Text("El archivo \"${item.fileName}\" se moverá a la Papelera local por 30 días.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.moveToTrash(listOf(item.id))
                        itemToDelete = null
                    }
                ) {
                    Text("Mover a Papelera", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun HeroStagePrint(
    item: MediaItemEntity,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val model: Any? = remember(
        item.id,
        item.localUri,
        item.localThumbPath,
        item.localHdPreviewPath,
        item.telegramThumbFileId,
        item.hasLocalCopy,
        item.mediaType
    ) {
        when {
            item.hasLocalCopy && !item.localUri.isNullOrBlank() -> {
                val uri = Uri.parse(item.localUri)
                if (item.mediaType == MediaType.VIDEO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    LocalVideoThumbModel(uri = uri, defaultSizePx = 960)
                } else uri
            }
            !item.localHdPreviewPath.isNullOrBlank() ||
                !item.localThumbPath.isNullOrBlank() ||
                !item.telegramThumbFileId.isNullOrBlank() -> CloudThumbModel(
                mediaId = item.id,
                localThumbPath = item.localThumbPath,
                localHdPreviewPath = item.localHdPreviewPath,
                telegramThumbFileId = item.telegramThumbFileId,
                preferHd = true
            )
            else -> null
        }
    }

    val request = remember(model) {
        model?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(1080, 1080)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .build()
        }
    }

    PrintedPhotoFrame(
        mattePadding = 10.dp,
        cornerRadius = CistaRadii.card,
        elevation = 8.dp,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(
                    if (item.width > 0 && item.height > 0) {
                        (item.width.toFloat() / item.height.toFloat()).coerceIn(0.75f, 1.5f)
                    } else 4f / 3f
                )
        ) {
            if (request != null) {
                AsyncImage(
                    model = request,
                    contentDescription = item.fileName,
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
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            if (item.mediaType == MediaType.VIDEO) {
                Surface(
                    shape = RoundedCornerShape(CistaRadii.pill),
                    color = CistaThemeDefaults.colors.scrim,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Reproducir video",
                        tint = CistaThemeDefaults.colors.onScrim,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(32.dp)
                    )
                }
            }

            // Tabular camera-table timestamp ribbon on bottom-right corner
            FilmTimestampRibbon(
                timestampText = Formatters.formatCameraTimestamp(item.dateTaken),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
        }
    }
}

@Composable
private fun DsiActionCapsule(
    item: MediaItemEntity,
    transfer: ViewerTransferState,
    onToggleMark: (DsiMark) -> Unit,
    onTelegramAction: () -> Unit
) {
    val ext = CistaThemeDefaults.colors
    val mark = item.effectiveMark
    val capsuleColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val borderColor = MaterialTheme.colorScheme.outlineVariant

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(CistaRadii.pill),
            color = capsuleColor,
            shadowElevation = if (ext.isDark) 0.dp else 4.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                IconButton(
                    onClick = { onToggleMark(DsiMark.STAR) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (mark == DsiMark.STAR) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = "Estrella",
                        tint = if (mark == DsiMark.STAR) ext.dsiStar else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { onToggleMark(DsiMark.CLOVER) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (mark == DsiMark.CLOVER) CistaIcons.CloverFilled else CistaIcons.CloverOutlined,
                        contentDescription = "Trébol",
                        tint = if (mark == DsiMark.CLOVER) ext.dsiClover else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { onToggleMark(DsiMark.HEART) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (mark == DsiMark.HEART) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Corazón",
                        tint = if (mark == DsiMark.HEART) ext.dsiHeart else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 4th slot: Smart Telegram Upload/Download/Backed-up action
                IconButton(
                    onClick = onTelegramAction,
                    enabled = !transfer.isLoading,
                    modifier = Modifier.size(48.dp)
                ) {
                    when {
                        transfer.isLoading -> CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        item.syncState == SyncState.CLOUD_ONLY -> Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = "Descargar desde Telegram",
                            tint = ext.statusCloudOnlyFg
                        )
                        item.isInCloud -> Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = "Respaldado en Telegram",
                            tint = ext.statusBackedUpFg
                        )
                        else -> Icon(
                            imageVector = Icons.Rounded.CloudUpload,
                            contentDescription = "Subir a Telegram",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Tactile caret pointing toward the selected filmstrip frame
        Canvas(modifier = Modifier.size(width = 16.dp, height = 8.dp)) {
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
                close()
            }
            drawPath(path, color = capsuleColor)
        }
    }
}

@Composable
private fun AlbumFilmstripRow(
    slots: List<AlbumStripSlot>,
    selectedMediaIndex: Int,
    onSelectMediaIndex: (Int) -> Unit
) {
    val listState = rememberLazyListState()
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val ext = CistaThemeDefaults.colors
    val context = LocalContext.current

    LaunchedEffect(selectedMediaIndex, slots.size) {
        val targetSlot = AlbumStripBuilder.slotIndexForMediaIndex(slots, selectedMediaIndex)
        if (targetSlot >= 0) {
            listState.animateScrollToItem(targetSlot.coerceAtLeast(0))
        }
    }

    LazyRow(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(94.dp)
    ) {
        items(
            items = slots,
            key = { it.slotKey },
            contentType = { slot -> if (slot is AlbumStripSlot.DateMilestone) "milestone" else "thumb" }
        ) { slot ->
            when (slot) {
                is AlbumStripSlot.DateMilestone -> {
                    // Dark rounded-square Date Milestone card (inspired by DSi album divider)
                    Surface(
                        shape = RoundedCornerShape(CistaRadii.milestone),
                        color = ext.dateMilestoneBg,
                        contentColor = ext.dateMilestoneFg,
                        modifier = Modifier
                            .size(width = 66.dp, height = 74.dp)
                            .clickable { onSelectMediaIndex(slot.firstMediaIndex) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.Start
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = ext.dateMilestoneFg,
                                modifier = Modifier.size(14.dp)
                            )
                            Column {
                                Text(
                                    text = slot.dayMonthLabel,
                                    style = CistaMonoTextStyle.copy(
                                        color = ext.dateMilestoneFg,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 13.sp
                                    ),
                                    maxLines = 1
                                )
                                Text(
                                    text = slot.yearLabel,
                                    style = CistaMonoTextStyle.copy(
                                        color = ext.dateMilestoneFg.copy(alpha = 0.85f),
                                        fontSize = 12.sp,
                                        lineHeight = 13.sp
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                is AlbumStripSlot.MediaSlot -> {
                    val isSelected = slot.mediaIndex == selectedMediaIndex
                    val item = slot.item
                    val model: Any? = remember(
                        item.id,
                        item.localUri,
                        item.localThumbPath,
                        item.localHdPreviewPath,
                        item.telegramThumbFileId,
                        item.hasLocalCopy
                    ) {
                        when {
                            item.hasLocalCopy && !item.localUri.isNullOrBlank() -> {
                                val uri = Uri.parse(item.localUri)
                                if (item.mediaType == MediaType.VIDEO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    LocalVideoThumbModel(uri, defaultSizePx = 180)
                                } else uri
                            }
                            !item.localThumbPath.isNullOrBlank() ||
                                !item.localHdPreviewPath.isNullOrBlank() ||
                                !item.telegramThumbFileId.isNullOrBlank() -> CloudThumbModel(
                                mediaId = item.id,
                                localThumbPath = item.localThumbPath,
                                localHdPreviewPath = item.localHdPreviewPath,
                                telegramThumbFileId = item.telegramThumbFileId,
                                preferHd = false
                            )
                            else -> null
                        }
                    }
                    val req = remember(model) {
                        model?.let {
                            ImageRequest.Builder(context)
                                .data(it)
                                .size(180, 180)
                                .precision(Precision.INEXACT)
                                .crossfade(false)
                                .build()
                        }
                    }
                    PrintedPhotoFrame(
                        mattePadding = 3.dp,
                        cornerRadius = CistaRadii.thumbPrint,
                        elevation = if (isSelected) 4.dp else 1.dp,
                        highlighted = isSelected,
                        modifier = Modifier
                            .size(width = if (isSelected) 76.dp else 66.dp, height = if (isSelected) 76.dp else 66.dp)
                            .clickable { onSelectMediaIndex(slot.mediaIndex) }
                    ) {
                        if (req != null) {
                            AsyncImage(
                                model = req,
                                contentDescription = item.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrubberAndArrowBar(
    currentIndex: Int,
    totalCount: Int,
    onIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { onIndexChange(AlbumStripBuilder.prevMediaIndex(currentIndex, totalCount)) },
            enabled = currentIndex > 0,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = "Anterior"
            )
        }
        if (totalCount > 1) {
            Slider(
                value = currentIndex.toFloat(),
                onValueChange = { onIndexChange(it.toInt().coerceIn(0, totalCount - 1)) },
                valueRange = 0f..(totalCount - 1).toFloat(),
                modifier = Modifier.weight(1f)
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        IconButton(
            onClick = { onIndexChange(AlbumStripBuilder.nextMediaIndex(currentIndex, totalCount)) },
            enabled = currentIndex < totalCount - 1,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Siguiente"
            )
        }
    }
}

@Composable
private fun MesaBottomActionBar(
    isSlideshowPlaying: Boolean,
    onToggleSlideshow: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CistaRadii.card),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onToggleSlideshow,
                modifier = Modifier.height(48.dp)
            ) {
                Icon(
                    imageVector = if (isSlideshowPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isSlideshowPlaying) "Pausar" else "Presentación")
            }
            TextButton(
                onClick = onShare,
                modifier = Modifier.height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Compartir")
            }
            TextButton(
                onClick = onDelete,
                modifier = Modifier.height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Eliminar", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun handleSmartTelegramAction(item: MediaItemEntity, viewModel: CistaViewModel) {
    when {
        item.syncState == SyncState.CLOUD_ONLY -> viewModel.downloadCloudItem(item, saveToGallery = true)
        item.isInCloud -> viewModel.showMessage("Este archivo ya está respaldado en Telegram.")
        else -> viewModel.uploadSingleItem(item)
    }
}

private fun shareMediaItem(context: Context, item: MediaItemEntity, viewModel: CistaViewModel) {
    val uri: Uri? = item.localUri?.let(Uri::parse)
    if (uri != null) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(item.fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Compartir archivo"))
        }
    } else if (item.isInCloud) {
        viewModel.downloadCloudItem(item, saveToGallery = false) { downloaded: File ->
            val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", downloaded)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType
                putExtra(Intent.EXTRA_STREAM, shareUri)
                clipData = ClipData.newRawUri(item.fileName, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(Intent.createChooser(shareIntent, "Compartir archivo"))
            }
        }
    }
}
