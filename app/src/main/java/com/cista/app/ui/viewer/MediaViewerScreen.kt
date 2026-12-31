package com.cista.app.ui.viewer

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cista.app.core.Formatters
import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import com.cista.app.data.media.CloudThumbModel
import com.cista.app.data.media.RichMediaMetadata
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.ViewerTransferState
import com.cista.app.ui.components.CistaIcons
import com.cista.app.ui.components.syncStateSpanishLabel
import com.cista.app.ui.theme.CistaMonoTextStyle
import com.cista.app.ui.theme.DsiCloverColorDark
import com.cista.app.ui.theme.DsiHeartColorDark
import com.cista.app.ui.theme.DsiStarColorDark
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MediaViewerScreen(
    initialMediaId: String,
    viewModel: CistaViewModel,
    onBack: () -> Unit,
    onRequestFreeUpSpace: (List<MediaItemEntity>) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val usesAlbumScope by viewModel.viewerUsesAlbumScope.collectAsStateWithLifecycle()
    val albumItems by viewModel.albumDetailItems.collectAsStateWithLifecycle()
    val filtered by viewModel.filteredMedia.collectAsStateWithLifecycle()
    val allMedia by viewModel.allMedia.collectAsStateWithLifecycle()
    val trashed by viewModel.trashedMedia.collectAsStateWithLifecycle()
    val transferByMediaId by viewModel.viewerTransferByMediaId.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    val mediaList = remember(usesAlbumScope, albumItems, filtered, allMedia, trashed, initialMediaId) {
        when {
            usesAlbumScope && albumItems.any { it.id == initialMediaId } -> albumItems
            filtered.any { it.id == initialMediaId } -> filtered
            allMedia.any { it.id == initialMediaId } -> allMedia
            else -> trashed.filter { it.id == initialMediaId }
        }
    }

    if (mediaList.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text("Elemento no encontrado", color = Color.White)
        }
        return
    }

    val startIndex = remember(initialMediaId, mediaList) {
        mediaList.indexOfFirst { it.id == initialMediaId }.coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(initialPage = startIndex) { mediaList.size }
    val currentItem = mediaList[pagerState.currentPage.coerceIn(0, mediaList.lastIndex)]
    val transferState = transferByMediaId[currentItem.id] ?: ViewerTransferState()

    LaunchedEffect(currentItem.id) {
        viewModel.openViewer(currentItem.id, fromAlbumScope = usesAlbumScope)
    }

    var showChrome by remember { mutableStateOf(true) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showFreeSingleDialog by remember { mutableStateOf(false) }
    val dismissOffset = remember { Animatable(0f) }

    Scaffold(
        containerColor = Color.Black,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Black.copy(alpha = 0.72f),
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White
                    ),
                    title = {
                        Column {
                            Text(
                                currentItem.fileName,
                                maxLines = 1,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "${pagerState.currentPage + 1}/${mediaList.size} · ${syncStateSpanishLabel(currentItem.syncState)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.80f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Volver"
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            scope.launch { shareMediaItem(context, currentItem, viewModel) }
                        }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Compartir")
                        }
                        if (!currentItem.isInCloud && currentItem.hasLocalCopy) {
                            IconButton(
                                enabled = !transferState.isLoading,
                                onClick = { viewModel.uploadSingleItem(currentItem) }
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = "Respaldar ahora")
                            }
                        }
                        if (currentItem.isInCloud && !currentItem.hasLocalCopy) {
                            IconButton(
                                enabled = !transferState.isLoading,
                                onClick = { viewModel.downloadCloudItem(currentItem, saveToGallery = true) }
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = "Descargar al teléfono")
                            }
                        }
                        if (currentItem.syncState == SyncState.BACKED_UP &&
                            currentItem.hasLocalCopy &&
                            currentItem.verifiedAt != null
                        ) {
                            IconButton(onClick = { showFreeSingleDialog = true }) {
                                Icon(
                                    Icons.Rounded.CleaningServices,
                                    contentDescription = "Liberar copia local"
                                )
                            }
                        }
                        IconButton(onClick = { showInfoSheet = true }) {
                            Icon(Icons.Rounded.Info, contentDescription = "Metadatos")
                        }
                        IconButton(onClick = {
                            viewModel.moveToTrash(listOf(currentItem.id))
                            if (mediaList.size <= 1) onBack()
                        }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Mover a papelera")
                        }
                    }
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DsiMarkButton(
                            mark = DsiMark.HEART,
                            active = currentItem.effectiveMark == DsiMark.HEART,
                            icon = Icons.Rounded.Favorite,
                            activeColor = DsiHeartColorDark,
                            onClick = { viewModel.toggleDsiMark(currentItem, DsiMark.HEART) }
                        )
                        DsiMarkButton(
                            mark = DsiMark.CLOVER,
                            active = currentItem.effectiveMark == DsiMark.CLOVER,
                            icon = CistaIcons.CloverFilled,
                            activeColor = DsiCloverColorDark,
                            onClick = { viewModel.toggleDsiMark(currentItem, DsiMark.CLOVER) }
                        )
                        DsiMarkButton(
                            mark = DsiMark.STAR,
                            active = currentItem.effectiveMark == DsiMark.STAR,
                            icon = Icons.Rounded.Star,
                            activeColor = DsiStarColorDark,
                            onClick = { viewModel.toggleDsiMark(currentItem, DsiMark.STAR) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black)
                .graphicsLayer {
                    translationY = dismissOffset.value.coerceAtLeast(0f)
                    alpha = (1f - (dismissOffset.value / 700f)).coerceIn(0.45f, 1f)
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { showChrome = !showChrome })
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, dragAmount ->
                            if (dragAmount > 0 || dismissOffset.value > 0f) {
                                scope.launch {
                                    dismissOffset.snapTo((dismissOffset.value + dragAmount).coerceAtLeast(0f))
                                }
                            }
                        },
                        onDragEnd = {
                            if (dismissOffset.value > 180f) {
                                onBack()
                            } else {
                                scope.launch {
                                    dismissOffset.animateTo(0f, animationSpec = spring(stiffness = 420f))
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                dismissOffset.animateTo(0f, animationSpec = spring(stiffness = 420f))
                            }
                        }
                    )
                }
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val pageItem = mediaList[page]
                val pageTransfer = transferByMediaId[pageItem.id] ?: ViewerTransferState()
                ViewerPageContent(
                    item = pageItem,
                    isActivePage = page == pagerState.currentPage,
                    isTransferLoading = pageTransfer.isLoading,
                    viewModel = viewModel,
                    onRequestDownloadToCache = { onDone ->
                        viewModel.downloadCloudItem(pageItem, saveToGallery = false, onReady = onDone)
                    },
                    onToggleChrome = { showChrome = !showChrome }
                )
            }

            if (transferState.isLoading) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(20.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                transferState.statusText.ifBlank { "Transfiriendo…" },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "${(transferState.progress * 100f).toInt().coerceIn(0, 100)}%",
                                style = CistaMonoTextStyle
                            )
                        }
                        LinearProgressIndicator(
                            progress = { transferState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showInfoSheet) {
        ModalBottomSheet(onDismissRequest = { showInfoSheet = false }) {
            MetadataDetailsSheet(
                item = currentItem,
                onSaveTags = { tags -> viewModel.updateMediaTags(currentItem.id, tags) }
            )
        }
    }

    if (showFreeSingleDialog) {
        AlertDialog(
            onDismissRequest = { showFreeSingleDialog = false },
            title = { Text("¿Liberar copia local?") },
            text = {
                Text(
                    "Se borrará \"${currentItem.fileName}\" (${Formatters.formatBytes(currentItem.sizeBytes)}) de este teléfono. " +
                        "Seguirá visible como vista previa en tu galería y podrás descargarlo en calidad original desde Telegram cuando quieras."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFreeSingleDialog = false
                        onRequestFreeUpSpace(listOf(currentItem))
                    }
                ) { Text("Liberar espacio") }
            },
            dismissButton = {
                TextButton(onClick = { showFreeSingleDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun DsiMarkButton(
    mark: DsiMark,
    active: Boolean,
    icon: ImageVector,
    activeColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (active) activeColor.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.10f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = mark.label,
                tint = if (active) activeColor else Color.White.copy(alpha = 0.80f),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = mark.label,
                color = if (active) activeColor else Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ViewerPageContent(
    item: MediaItemEntity,
    isActivePage: Boolean,
    isTransferLoading: Boolean,
    viewModel: CistaViewModel,
    onRequestDownloadToCache: ((File) -> Unit) -> Unit,
    onToggleChrome: () -> Unit
) {
    val context = LocalContext.current
    var playableUri by remember(item.id, item.localUri, item.cachedCloudPath) {
        mutableStateOf(item.localUri?.let(Uri::parse))
    }

    // Resolve cached cloud file strictly off the Main Thread
    LaunchedEffect(item.id, item.localUri, item.cachedCloudPath) {
        playableUri = viewModel.resolvePlayableMediaUri(item)
    }

    val cloudPreviewRequest = remember(
        item.id,
        item.localThumbPath,
        item.localHdPreviewPath,
        item.telegramThumbFileId
    ) {
        val hasAny = !item.localHdPreviewPath.isNullOrBlank() ||
            !item.localThumbPath.isNullOrBlank() ||
            !item.telegramThumbFileId.isNullOrBlank()
        if (!hasAny) null
        else ImageRequest.Builder(context)
            .data(
                CloudThumbModel(
                    mediaId = item.id,
                    localThumbPath = item.localThumbPath,
                    localHdPreviewPath = item.localHdPreviewPath,
                    telegramThumbFileId = item.telegramThumbFileId,
                    preferHd = true
                )
            )
            .crossfade(false)
            .build()
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val uri = playableUri
        if (uri != null) {
            if (item.mediaType == MediaType.VIDEO) {
                VideoPlayerBox(uri = uri, playWhenReady = isActivePage)
            } else {
                ZoomableImageBox(
                    model = uri,
                    contentDescription = item.fileName,
                    onTap = onToggleChrome
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                if (cloudPreviewRequest != null) {
                    AsyncImage(
                        model = cloudPreviewRequest,
                        contentDescription = item.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                    )
                }
                Text(
                    text = if (item.isChunked) {
                        "Vista previa · Respaldado en Telegram (${item.chunkCount} partes · ${Formatters.formatBytes(item.sizeBytes)})"
                    } else {
                        "Vista previa · Respaldado en Telegram (${Formatters.formatBytes(item.sizeBytes)})"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.90f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        enabled = !isTransferLoading,
                        onClick = {
                            onRequestDownloadToCache { file ->
                                playableUri = Uri.fromFile(file)
                            }
                        }
                    ) {
                        Text(if (item.mediaType == MediaType.VIDEO) "Cargar y reproducir" else "Ver original")
                    }
                    OutlinedButton(
                        enabled = !isTransferLoading,
                        onClick = { viewModel.downloadCloudItem(item, saveToGallery = true) }
                    ) {
                        Text("Guardar", color = Color.White)
                    }
                }
            }
        }
    }
}

private suspend fun shareMediaItem(context: Context, item: MediaItemEntity, viewModel: CistaViewModel) {
    val resolvedUri = viewModel.resolvePlayableMediaUri(item)
    val shareUri: Uri? = when {
        resolvedUri == null -> null
        resolvedUri.scheme == "file" -> {
            val file = File(resolvedUri.path ?: return)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        else -> resolvedUri
    }
    if (shareUri != null) {
        launchShareIntent(context, shareUri, item.mimeType, item.fileName)
    } else if (item.isInCloud) {
        viewModel.showMessage("Descargando desde Telegram para compartir…")
        viewModel.downloadCloudItem(item, saveToGallery = false) { file ->
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            launchShareIntent(context, contentUri, item.mimeType, item.fileName)
        }
    } else {
        viewModel.showMessage("No hay archivo disponible para compartir.")
    }
}

private fun launchShareIntent(context: Context, uri: Uri, mimeType: String, fileName: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType.ifBlank { "*/*" }
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(fileName, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Compartir con…"))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ZoomableImageBox(
    model: Any,
    contentDescription: String,
    onTap: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        offset = if (nextScale > 1f) offset + panChange else Offset.Zero
    }

    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offset.x,
                translationY = offset.y
            )
            .then(
                if (scale > 1.01f) Modifier.transformable(transformState)
                else Modifier.transformable(transformState, canPan = { false })
            )
    )
}

@Composable
private fun VideoPlayerBox(uri: Uri, playWhenReady: Boolean) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
        }
    }
    LaunchedEffect(playWhenReady) {
        player.playWhenReady = playWhenReady
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetadataDetailsSheet(
    item: MediaItemEntity,
    onSaveTags: (List<String>) -> Unit
) {
    val json = remember { Json { ignoreUnknownKeys = true } }
    val meta = remember(item.metadataJson) {
        item.metadataJson?.let { runCatching { json.decodeFromString(RichMediaMetadata.serializer(), it) }.getOrNull() }
    }
    var newTagText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Información y metadatos", style = MaterialTheme.typography.titleLarge)
        MetaRow("Archivo", item.fileName)
        MetaRow("Estado", syncStateSpanishLabel(item.syncState))
        if (item.effectiveMark != DsiMark.NONE) {
            MetaRow("Marcador", item.effectiveMark.label)
        }
        MetaRow("Tamaño", Formatters.formatBytes(item.sizeBytes))
        MetaRow("Formato", item.formatExtension)
        if (item.width > 0 && item.height > 0) {
            MetaRow("Dimensiones", "${item.width} × ${item.height} px")
        }
        if (item.mediaType == MediaType.VIDEO && item.durationMs > 0L) {
            MetaRow("Duración", Formatters.formatDuration(item.durationMs))
        }
        MetaRow("Capturada", Formatters.formatTimestamp(item.dateTaken))
        MetaRow("Carpeta", item.bucketName)
        item.dominantColor?.let { colorName ->
            val label = runCatching { DominantColorBucket.valueOf(colorName).label }.getOrDefault(colorName)
            MetaRow("Color dominante", label)
        }
        if (item.isChunked) {
            MetaRow("Respaldo fragmentado", "${item.chunkCount} partes de 19 MB")
        }
        item.sha256?.let { sha ->
            MetaRow("Huella SHA-256", "${sha.take(16)}…")
        }

        if (item.aiLabelsList.isNotEmpty()) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text("Reconocimiento visual (sin conexión)", fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item.aiLabelsList.take(10).forEach { label ->
                    AssistChip(onClick = {}, label = { Text(label) })
                }
            }
        }

        if (meta != null) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            if (item.mediaType == MediaType.PHOTO) {
                Text("Cámara y datos técnicos", fontWeight = FontWeight.SemiBold)
                meta.cameraMake?.let { MetaRow("Marca", it) }
                meta.cameraModel?.let { MetaRow("Modelo", it) }
                meta.lensModel?.let { MetaRow("Lente", it) }
                Formatters.formatAperture(meta.apertureRaw)?.let { MetaRow("Apertura", it) }
                Formatters.formatShutterSpeed(meta.shutterRaw)?.let { MetaRow("Obturación", it) }
                meta.iso?.let { MetaRow("ISO", it) }
                Formatters.formatFocalLength(meta.focalLengthRaw)?.let { MetaRow("Distancia focal", it) }
                Formatters.formatFlash(meta.flashRaw)?.let { MetaRow("Flash", it.first) }
            } else {
                Text("Detalles técnicos del video", fontWeight = FontWeight.SemiBold)
                meta.frameRate?.let { MetaRow("Cuadros por segundo", "%.1f fps".format(it)) }
                meta.bitrateBps?.let { MetaRow("Tasa de bits", "%.1f Mbps".format(it / 1_000_000.0)) }
                meta.videoCodec?.let { MetaRow("Códec", it) }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        Text("Etiquetas personales", fontWeight = FontWeight.SemiBold)
        if (item.tagsList.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item.tagsList.forEach { tag ->
                    AssistChip(
                        onClick = { onSaveTags(item.tagsList - tag) },
                        label = { Text("#$tag ×") }
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newTagText,
                onValueChange = { newTagText = it },
                placeholder = { Text("Añadir etiqueta (ej. vacaciones)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = newTagText.isNotBlank(),
                onClick = {
                    onSaveTags(item.tagsList + newTagText)
                    newTagText = ""
                }
            ) {
                Text("Añadir")
            }
        }
    }
}

@Composable
private fun MetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            value,
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
