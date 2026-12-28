package com.cista.app.ui.batches

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cista.app.core.Formatters
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchJobEntity
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.MediaType
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.theme.StatusBackedUp
import com.cista.app.ui.theme.StatusQueued
import kotlin.math.roundToInt

private enum class DateRangePreset(val label: String, val daysBack: Long?) {
    ALL("Todas las fechas", null),
    LAST_7("Últimos 7 días", 7L),
    LAST_30("Últimos 30 días", 30L),
    LAST_90("Últimos 3 meses", 90L)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchesScreen(
    viewModel: CistaViewModel,
    onOpenOnboarding: () -> Unit
) {
    val config by viewModel.config.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val deviceAlbums by viewModel.deviceAlbums.collectAsState()
    val activeJob by viewModel.activeBatchJob.collectAsState()
    val batchJobs by viewModel.batchJobs.collectAsState()

    var direction by remember { mutableStateOf(BatchDirection.UPLOAD) }
    var selectedBuckets by remember { mutableStateOf<Set<String>>(emptySet()) }
    var includePhotos by remember { mutableStateOf(true) }
    var includeVideos by remember { mutableStateOf(true) }
    var datePreset by remember { mutableStateOf(DateRangePreset.ALL) }
    var sortOrder by remember { mutableStateOf(BatchSortOrder.NEWEST_FIRST) }
    var maxFilesSlider by remember { mutableFloatStateOf(25f) }
    var maxMbSlider by remember { mutableFloatStateOf(250f) }
    var wifiOnly by remember { mutableStateOf(true) }

    val criteria = remember(
        direction, selectedBuckets, includePhotos, includeVideos,
        datePreset, sortOrder, maxFilesSlider, maxMbSlider, wifiOnly, config.largeFileWarningMb
    ) {
        val types = buildSet {
            if (includePhotos) add(MediaType.PHOTO)
            if (includeVideos) add(MediaType.VIDEO)
        }
        val fromDate = datePreset.daysBack?.let { days ->
            System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L
        }
        BatchSelectionCriteria(
            direction = direction,
            bucketNames = selectedBuckets,
            mediaTypes = types,
            fromDateMillis = fromDate,
            maxFilesInBatch = maxFilesSlider.roundToInt(),
            maxTotalBatchBytes = maxMbSlider.roundToInt().toLong() * 1024L * 1024L,
            sortOrder = sortOrder,
            wifiOnly = wifiOnly,
            largeFileWarningBytes = config.largeFileWarningMb.toLong() * 1024L * 1024L
        )
    }

    val planned = remember(allMedia, criteria) { viewModel.planBatch(criteria) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Lotes a medida", fontWeight = FontWeight.Bold) })
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (activeJob != null) {
                item {
                    ActiveBatchMonitorCard(
                        job = activeJob!!,
                        onPause = { viewModel.pauseBatch(activeJob!!.id) },
                        onResume = { viewModel.resumeBatch(activeJob!!.id) },
                        onCancel = { viewModel.cancelBatch(activeJob!!.id) }
                    )
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("Crear lote gradual", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Sube o descarga poco a poco respetando los límites de Telegram, con pausa y reanudación en cualquier momento.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Upload vs Download toggle
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = direction == BatchDirection.UPLOAD,
                                onClick = { direction = BatchDirection.UPLOAD },
                                shape = SegmentedButtonDefaults.itemShape(0, 2),
                                icon = { Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            ) { Text("Subir a Telegram") }
                            SegmentedButton(
                                selected = direction == BatchDirection.DOWNLOAD,
                                onClick = { direction = BatchDirection.DOWNLOAD },
                                shape = SegmentedButtonDefaults.itemShape(1, 2),
                                icon = { Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            ) { Text("Descargar al teléfono") }
                        }

                        // Type chips
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = includePhotos,
                                onClick = { includePhotos = !includePhotos },
                                label = { Text("Fotos") }
                            )
                            FilterChip(
                                selected = includeVideos,
                                onClick = { includeVideos = !includeVideos },
                                label = { Text("Videos") }
                            )
                        }

                        // Date range presets
                        Text("Rango de fechas", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(DateRangePreset.entries) { preset ->
                                FilterChip(
                                    selected = datePreset == preset,
                                    onClick = { datePreset = preset },
                                    label = { Text(preset.label) }
                                )
                            }
                        }

                        // Device folders filter
                        if (deviceAlbums.isNotEmpty()) {
                            Text("Carpetas (vacío = todas)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(deviceAlbums.take(12)) { folder ->
                                    val chosen = folder.bucketName in selectedBuckets
                                    FilterChip(
                                        selected = chosen,
                                        onClick = {
                                            selectedBuckets = if (chosen) selectedBuckets - folder.bucketName
                                            else selectedBuckets + folder.bucketName
                                        },
                                        label = { Text("${folder.bucketName} (${folder.itemCount})") }
                                    )
                                }
                            }
                        }

                        // Max files cap
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Máximo de archivos por lote", fontWeight = FontWeight.Medium)
                                Text("${maxFilesSlider.roundToInt()} archivos", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = maxFilesSlider,
                                onValueChange = { maxFilesSlider = it },
                                valueRange = 5f..150f,
                                steps = 28
                            )
                        }

                        // Max MB cap
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Tamaño aproximado del lote", fontWeight = FontWeight.Medium)
                                Text("${maxMbSlider.roundToInt()} MB", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = maxMbSlider,
                                onValueChange = { maxMbSlider = it },
                                valueRange = 50f..2000f,
                                steps = 38
                            )
                        }

                        // Order toggle
                        Text("Orden de envío", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = sortOrder == BatchSortOrder.NEWEST_FIRST,
                                onClick = { sortOrder = BatchSortOrder.NEWEST_FIRST },
                                label = { Text("Más recientes primero") }
                            )
                            FilterChip(
                                selected = sortOrder == BatchSortOrder.OLDEST_FIRST,
                                onClick = { sortOrder = BatchSortOrder.OLDEST_FIRST },
                                label = { Text("Más antiguos primero") }
                            )
                        }

                        // Wi-Fi only switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Ejecutar solo con Wi-Fi", fontWeight = FontWeight.Medium)
                                Text(
                                    "Pausa automáticamente si pierdes la red Wi-Fi.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                        }

                        // Live batch preview summary
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Resumen del lote: ${planned.selectedItems.size} elementos · ${Formatters.formatBytes(planned.totalBytes)}",
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (planned.totalEligibleBeforeCaps > planned.selectedItems.size) {
                                    Text(
                                        text = "Quedarán ${planned.totalEligibleBeforeCaps - planned.selectedItems.size} pendientes para los próximos lotes.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (planned.chunkedItemsCount > 0) {
                                    Text(
                                        text = "• ${planned.chunkedItemsCount} archivo(s) >20 MB se dividirán y reensamblarán automáticamente sin pérdida.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (planned.largeFilesAboveWarning.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StatusQueued, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = "Aviso: incluye ${planned.largeFilesAboveWarning.size} video(s) mayores a ${config.largeFileWarningMb} MB.",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = StatusQueued
                                        )
                                    }
                                }
                            }
                        }

                        if (!config.isConfigured) {
                            Button(
                                onClick = onOpenOnboarding,
                                modifier = Modifier.fillMaxWidth().height(50.dp)
                            ) {
                                Text("Conectar Telegram para iniciar lotes")
                            }
                        } else {
                            Button(
                                enabled = planned.selectedItems.isNotEmpty(),
                                onClick = {
                                    val label = if (direction == BatchDirection.UPLOAD) {
                                        "Respaldo (${planned.selectedItems.size} elem.)"
                                    } else {
                                        "Descarga (${planned.selectedItems.size} elem.)"
                                    }
                                    viewModel.launchCustomBatch(label, criteria)
                                },
                                modifier = Modifier.fillMaxWidth().height(50.dp)
                            ) {
                                Text(
                                    if (direction == BatchDirection.UPLOAD)
                                        "Iniciar lote de subida (${planned.selectedItems.size})"
                                    else
                                        "Iniciar lote de descarga (${planned.selectedItems.size})"
                                )
                            }
                        }
                    }
                }
            }

            if (batchJobs.isNotEmpty()) {
                item {
                    Text("Historial reciente de lotes", style = MaterialTheme.typography.titleMedium)
                }
                items(batchJobs.take(10), key = { it.id }) { job ->
                    BatchHistoryCard(
                        job = job,
                        onResume = { viewModel.resumeBatch(job.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveBatchMonitorCard(
    job: BatchJobEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val overallProgress = if (job.totalItems > 0) {
        job.completedItems.toFloat() / job.totalItems.toFloat()
    } else 0f

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(job.title, fontWeight = FontWeight.Bold)
                Text(
                    "${job.completedItems}/${job.totalItems}",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            LinearProgressIndicator(
                progress = { overallProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )

            job.currentFileName?.let { file ->
                Text("Archivo actual: $file", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                LinearProgressIndicator(
                    progress = { job.currentFileProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            job.statusMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodyMedium)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (job.status == BatchStatus.RUNNING) {
                    OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pausar")
                    }
                } else {
                    Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reanudar")
                    }
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cancelar")
                }
            }
        }
    }
}

@Composable
private fun BatchHistoryCard(
    job: BatchJobEntity,
    onResume: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(job.title, fontWeight = FontWeight.SemiBold)
                Text(
                    "${job.completedItems}/${job.totalItems} · ${Formatters.formatBytes(job.transferredBytes)} / ${Formatters.formatBytes(job.totalBytes)}",
                    style = MaterialTheme.typography.labelMedium
                )
                job.statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (job.status == BatchStatus.PAUSED) {
                OutlinedButton(onClick = onResume) { Text("Reanudar") }
            } else if (job.status == BatchStatus.COMPLETED) {
                Text("Listo", color = StatusBackedUp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
