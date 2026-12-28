package com.cista.app.ui.viewer

import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.cista.app.core.Formatters
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.media.RichMediaMetadata
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.components.syncStateSpanishLabel
import kotlinx.serialization.json.Json
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MediaViewerScreen(
    mediaId: String,
    viewModel: CistaViewModel,
    onBack: () -> Unit
) {
    val allMedia by viewModel.allMedia.collectAsState()
    val trashed by viewModel.trashedMedia.collectAsState()
    val transferState by viewModel.viewerTransfer.collectAsState()
    val item = remember(mediaId, allMedia, trashed) {
        allMedia.firstOrNull { it.id == mediaId } ?: trashed.firstOrNull { it.id == mediaId }
    }

    var showInfoSheet by remember { mutableStateOf(false) }
    var playableUri by remember { mutableStateOf<Uri?>(null) }

    if (item == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Elemento no encontrado")
        }
        return
    }

    LaunchedEffect(item.id, item.localUri, item.cachedCloudPath) {
        playableUri = when {
            !item.localUri.isNullOrBlank() -> Uri.parse(item.localUri)
            !item.cachedCloudPath.isNullOrBlank() && File(item.cachedCloudPath).exists() ->
                Uri.fromFile(File(item.cachedCloudPath))
            else -> null
        }
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.72f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                title = {
                    Column {
                        Text(item.fileName, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                        Text(
                            syncStateSpanishLabel(item.syncState),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.75f)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.toggleFavorite(item) }) {
                        Icon(
                            if (item.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Favorito",
                            tint = if (item.isFavorite) Color(0xFFFF5C77) else Color.White
                        )
                    }
                    if (!item.isInCloud && item.hasLocalCopy) {
                        IconButton(onClick = { viewModel.uploadSingleItem(item) }) {
                            Icon(Icons.Default.CloudUpload, contentDescription = "Respaldar ahora")
                        }
                    }
                    if (item.isInCloud && !item.hasLocalCopy) {
                        IconButton(onClick = {
                            viewModel.downloadCloudItem(item, saveToGallery = true) { file ->
                                playableUri = Uri.fromFile(file)
                            }
                        }) {
                            Icon(Icons.Default.CloudDownload, contentDescription = "Descargar al teléfono")
                        }
                    }
                    IconButton(onClick = { showInfoSheet = true }) {
                        Icon(Icons.Default.Info, contentDescription = "Metadatos")
                    }
                    IconButton(onClick = {
                        viewModel.moveToTrash(listOf(item.id))
                        onBack()
                    }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Mover a papelera")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val uri = playableUri
            if (uri != null) {
                if (item.mediaType == MediaType.VIDEO) {
                    VideoPlayerBox(uri = uri)
                } else {
                    ZoomableImageBox(model = uri, contentDescription = item.fileName)
                }
            } else {
                // Cloud-only item without cached original yet: show preview thumbnail + download button
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    if (!item.localThumbPath.isNullOrBlank()) {
                        AsyncImage(
                            model = File(item.localThumbPath),
                            contentDescription = item.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(280.dp)
                        )
                    }
                    Text(
                        text = if (item.isChunked) {
                            "Respaldado en Telegram (${item.chunkCount} partes · ${Formatters.formatBytes(item.sizeBytes)})"
                        } else {
                            "Respaldado en Telegram (${Formatters.formatBytes(item.sizeBytes)})"
                        },
                        color = Color.White
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            enabled = !transferState.isLoading,
                            onClick = {
                                viewModel.downloadCloudItem(item, saveToGallery = false) { file ->
                                    playableUri = Uri.fromFile(file)
                                }
                            }
                        ) {
                            Text(if (item.mediaType == MediaType.VIDEO) "Cargar y reproducir" else "Ver en calidad original")
                        }
                    }
                }
            }

            if (transferState.isLoading) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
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
                        Text(transferState.statusText.ifBlank { "Transfiriendo…" }, fontWeight = FontWeight.SemiBold)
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
                item = item,
                onSaveTags = { tags -> viewModel.updateMediaTags(item.id, tags) }
            )
        }
    }
}

@Composable
private fun ZoomableImageBox(model: Any, contentDescription: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        offset = if (scale > 1f) offset + panChange else Offset.Zero
    }

    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offset.x,
                translationY = offset.y
            )
            .transformable(transformState)
    )
}

@Composable
private fun VideoPlayerBox(uri: Uri) {
    val context = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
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
        MetaRow("Tamaño", Formatters.formatBytes(item.sizeBytes))
        MetaRow("Formato", item.mimeType)
        if (item.width > 0 && item.height > 0) {
            MetaRow("Dimensiones", "${item.width} × ${item.height} px")
        }
        if (item.mediaType == MediaType.VIDEO && item.durationMs > 0L) {
            MetaRow("Duración", Formatters.formatDuration(item.durationMs))
        }
        MetaRow("Capturada", Formatters.formatTimestamp(item.dateTaken))
        MetaRow("Carpeta", item.bucketName)
        if (item.isChunked) {
            MetaRow("Respaldo fragmentado", "${item.chunkCount} partes de 19 MB (reensamblado automático)")
        }
        item.sha256?.let { sha ->
            MetaRow("Huella SHA-256", "${sha.take(16)}…")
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
        Text("Etiquetas", fontWeight = FontWeight.SemiBold)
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
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.width(12.dp))
        Text(value, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
    }
}
