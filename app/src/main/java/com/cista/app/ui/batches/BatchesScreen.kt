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
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cista.app.core.Formatters
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchJobEntity
import com.cista.app.data.local.BatchSessionEntity
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.MediaType
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.theme.CistaMonoTextStyle
import com.cista.app.ui.theme.CistaRadii
import com.cista.app.ui.theme.CistaThemeDefaults
import kotlin.math.roundToInt

private enum class DateRangePreset(val label: String, val daysBack: Long?) {
    ALL("Todas las fechas", null),
    LAST_7("7 días", 7L),
    LAST_30("30 días", 30L),
    LAST_90("3 meses", 90L)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchesScreen(
    viewModel: CistaViewModel,
    onOpenOnboarding: () -> Unit
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val allMedia by viewModel.allMedia.collectAsStateWithLifecycle()
    val deviceAlbums by viewModel.deviceAlbums.collectAsStateWithLifecycle()
    val activeJob by viewModel.activeBatchJob.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val allSessions by viewModel.allSessions.collectAsStateWithLifecycle()
    val batchJobs by viewModel.batchJobs.collectAsStateWithLifecycle()

    var direction by remember { mutableStateOf(BatchDirection.UPLOAD) }
    var selectedBuckets by remember { mutableStateOf<Set<String>>(emptySet()) }
    var includePhotos by remember { mutableStateOf(true) }
    var includeVideos by remember { mutableStateOf(true) }
    var datePreset by remember { mutableStateOf(DateRangePreset.ALL) }
    var sortOrder by remember { mutableStateOf(BatchSortOrder.NEWEST_FIRST) }
    var fullAlbumMode by remember { mutableStateOf(false) }
    var maxFilesSlider by remember { mutableFloatStateOf(50f) }
    var maxMbSlider by remember { mutableFloatStateOf(500f) }
    var wifiOnly by remember { mutableStateOf(true) }
    var chargingOnly by remember { mutableStateOf(false) }

    val criteria = remember(
        direction, selectedBuckets, includePhotos, includeVideos,
        datePreset, sortOrder, fullAlbumMode, maxFilesSlider, maxMbSlider, wifiOnly, config.largeFileWarningMb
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
            maxFilesInBatch = if (fullAlbumMode) Int.MAX_VALUE else maxFilesSlider.roundToInt(),
            maxTotalBatchBytes = if (fullAlbumMode) Long.MAX_VALUE else maxMbSlider.roundToInt().toLong() * 1024L * 1024L,
            sortOrder = sortOrder,
            wifiOnly = wifiOnly,
            largeFileWarningBytes = config.largeFileWarningMb.toLong() * 1024L * 1024L
        )
    }

    val planned = remember(allMedia, criteria) { viewModel.planBatch(criteria) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Lotes", style = MaterialTheme.typography.headlineLarge) }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (activeSession != null) {
                item(key = "active_session") {
                    BatchSessionMonitorCard(
                        session = activeSession!!,
                        currentJob = activeJob?.takeIf { it.sessionId == activeSession!!.id },
                        onPause = { viewModel.pauseSession(activeSession!!.id) },
                        onResume = { viewModel.resumeSession(activeSession!!.id) },
                        onCancel = { viewModel.cancelSession(activeSession!!.id) },
                        onRetryFailed = { viewModel.retryFailedInSession(activeSession!!.id) }
                    )
                }
            } else if (activeJob != null) {
                item(key = "active_job") {
                    ActiveBatchMonitorCard(
                        job = activeJob!!,
                        onPause = { viewModel.pauseBatch(activeJob!!.id) },
                        onResume = { viewModel.resumeBatch(activeJob!!.id) },
                        onCancel = { viewModel.cancelBatch(activeJob!!.id) }
                    )
                }
            }

            item(key = "planner") {
                Card(
                    shape = RoundedCornerShape(CistaRadii.stage),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("Crear cola de transferencia", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Sube o descarga por tandas graduales o encola un álbum completo en lotes automáticos retomables.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = direction == BatchDirection.UPLOAD,
                                onClick = { direction = BatchDirection.UPLOAD },
                                shape = SegmentedButtonDefaults.itemShape(0, 2),
                                icon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            ) { Text("Subir") }
                            SegmentedButton(
                                selected = direction == BatchDirection.DOWNLOAD,
                                onClick = { direction = BatchDirection.DOWNLOAD },
                                shape = SegmentedButtonDefaults.itemShape(1, 2),
                                icon = { Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            ) { Text("Descargar") }
                        }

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
                            FilterChip(
                                selected = fullAlbumMode,
                                onClick = { fullAlbumMode = !fullAlbumMode },
                                label = { Text("Todo en lotes") }
                            )
                        }

                        Text("Rango de fechas", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(DateRangePreset.entries) { preset ->
                                FilterChip(
                                    selected = datePreset == preset,
                                    onClick = { datePreset = preset },
                                    label = { Text(preset.label) }
                                )
                            }
                        }

                        if (deviceAlbums.isNotEmpty()) {
                            Text("Carpetas (vacío = todas)", style = MaterialTheme.typography.titleSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(deviceAlbums.take(16)) { folder ->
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

                        if (!fullAlbumMode) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Máximo por lote", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${maxFilesSlider.roundToInt()} archivos",
                                        style = CistaMonoTextStyle,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = maxFilesSlider,
                                    onValueChange = { maxFilesSlider = it },
                                    valueRange = 5f..150f,
                                    steps = 28
                                )
                            }

                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Tamaño máximo del lote", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${maxMbSlider.roundToInt()} MB",
                                        style = CistaMonoTextStyle,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = maxMbSlider,
                                    onValueChange = { maxMbSlider = it },
                                    valueRange = 50f..2000f,
                                    steps = 38
                                )
                            }
                        }

                        Text("Orden de envío", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = sortOrder == BatchSortOrder.NEWEST_FIRST,
                                onClick = { sortOrder = BatchSortOrder.NEWEST_FIRST },
                                label = { Text("Más recientes") }
                            )
                            FilterChip(
                                selected = sortOrder == BatchSortOrder.OLDEST_FIRST,
                                onClick = { sortOrder = BatchSortOrder.OLDEST_FIRST },
                                label = { Text("Más antiguos") }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Solo con Wi-Fi", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Solo cargando", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = chargingOnly, onCheckedChange = { chargingOnly = it })
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Resumen: ${planned.selectedItems.size} elementos · ${Formatters.formatBytes(planned.totalBytes)}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (!fullAlbumMode && planned.totalEligibleBeforeCaps > planned.selectedItems.size) {
                                    Text(
                                        text = "Quedarán ${planned.totalEligibleBeforeCaps - planned.selectedItems.size} pendientes para el siguiente lote.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (planned.chunkedItemsCount > 0) {
                                    Text(
                                        text = "${planned.chunkedItemsCount} archivo(s) >20 MB se fragmentarán y reensamblarán automáticamente.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (planned.largeFilesAboveWarning.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = CistaThemeDefaults.colors.statusQueuedFg,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Incluye ${planned.largeFilesAboveWarning.size} video(s) mayores a ${config.largeFileWarningMb} MB.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = CistaThemeDefaults.colors.statusQueuedFg
                                        )
                                    }
                                }
                            }
                        }

                        if (!config.isConfigured) {
                            Button(
                                onClick = onOpenOnboarding,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) { Text("Conectar Telegram") }
                        } else {
                            Button(
                                enabled = planned.selectedItems.isNotEmpty(),
                                onClick = {
                                    val label = if (selectedBuckets.size == 1) {
                                        selectedBuckets.first()
                                    } else if (direction == BatchDirection.UPLOAD) {
                                        "Respaldo manual"
                                    } else {
                                        "Descarga manual"
                                    }
                                    if (fullAlbumMode && direction == BatchDirection.UPLOAD) {
                                        viewModel.startFullAlbumBackupSession(
                                            title = label,
                                            bucketName = selectedBuckets.singleOrNull(),
                                            wifiOnly = wifiOnly,
                                            chargingOnly = chargingOnly,
                                            sortOrder = sortOrder
                                        )
                                    } else {
                                        viewModel.launchCustomBatch(
                                            title = "$label (${planned.selectedItems.size})",
                                            criteria = criteria,
                                            chargingOnly = chargingOnly
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) {
                                Text(
                                    if (fullAlbumMode) "Iniciar respaldo en lotes (${planned.selectedItems.size})"
                                    else if (direction == BatchDirection.UPLOAD) "Subir lote (${planned.selectedItems.size})"
                                    else "Descargar lote (${planned.selectedItems.size})"
                                )
                            }
                        }
                    }
                }
            }

            if (allSessions.isNotEmpty()) {
                item(key = "sessions_header") {
                    Text("Sesiones de álbum completo", style = MaterialTheme.typography.titleMedium)
                }
                items(allSessions.take(8), key = { "sess_${it.id}" }) { session ->
                    SessionHistoryCard(
                        session = session,
                        onResume = { viewModel.resumeSession(session.id) },
                        onRetryFailed = { viewModel.retryFailedInSession(session.id) }
                    )
                }
            }

            if (batchJobs.isNotEmpty()) {
                item(key = "history_header") {
                    Text("Historial reciente de lotes", style = MaterialTheme.typography.titleMedium)
                }
                items(batchJobs.take(10), key = { "job_${it.id}" }) { job ->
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
private fun BatchSessionMonitorCard(
    session: BatchSessionEntity,
    currentJob: BatchJobEntity?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetryFailed: () -> Unit
) {
    val progress = if (session.totalItems > 0) {
        (session.completedItems + session.failedItems).toFloat() / session.totalItems.toFloat()
    } else 0f

    Card(
        shape = RoundedCornerShape(CistaRadii.card),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        session.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "Lote ${(session.completedBatches + 1).coerceAtMost(session.totalBatches)}/${session.totalBatches} · " +
                            "${Formatters.formatBytes(session.transferredBytes)} / ${Formatters.formatBytes(session.totalBytes)}",
                        style = CistaMonoTextStyle,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                Text(
                    "${session.completedItems}/${session.totalItems}",
                    style = CistaMonoTextStyle.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )

            currentJob?.currentFileName?.let { file ->
                Text(
                    "Archivo actual: $file",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1
                )
                LinearProgressIndicator(
                    progress = { currentJob.currentFileProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (session.failedItems > 0) {
                Text(
                    "${session.failedItems} archivo(s) tuvieron error y pueden reintentarse.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (session.status == BatchSessionStatus.RUNNING) {
                    OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Pausar")
                    }
                } else {
                    Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reanudar")
                    }
                }
                if (session.failedItems > 0) {
                    OutlinedButton(onClick = onRetryFailed, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reintentar")
                    }
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cancelar")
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
        shape = RoundedCornerShape(CistaRadii.card),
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
                Text(job.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    "${job.completedItems}/${job.totalItems}",
                    style = CistaMonoTextStyle.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            LinearProgressIndicator(progress = { overallProgress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            job.currentFileName?.let { file ->
                Text("Actual: $file", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                LinearProgressIndicator(progress = { job.currentFileProgress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
            job.statusMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (job.status == BatchStatus.RUNNING) {
                    OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pausar")
                    }
                } else {
                    Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reanudar")
                    }
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cancelar")
                }
            }
        }
    }
}

@Composable
private fun SessionHistoryCard(
    session: BatchSessionEntity,
    onResume: () -> Unit,
    onRetryFailed: () -> Unit
) {
    val ext = CistaThemeDefaults.colors
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(session.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${session.completedBatches}/${session.totalBatches} lotes · ${session.completedItems}/${session.totalItems} · ${Formatters.formatBytes(session.transferredBytes)}",
                    style = CistaMonoTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            when {
                session.status == BatchSessionStatus.PAUSED -> OutlinedButton(onClick = onResume) { Text("Reanudar") }
                session.failedItems > 0 -> OutlinedButton(onClick = onRetryFailed) { Text("Reintentar (${session.failedItems})") }
                session.status == BatchSessionStatus.COMPLETED -> Text(
                    "Listo",
                    style = MaterialTheme.typography.labelLarge,
                    color = ext.statusBackedUpFg
                )
            }
        }
    }
}

@Composable
private fun BatchHistoryCard(
    job: BatchJobEntity,
    onResume: () -> Unit
) {
    val ext = CistaThemeDefaults.colors
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(job.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${job.completedItems}/${job.totalItems} · ${Formatters.formatBytes(job.transferredBytes)} / ${Formatters.formatBytes(job.totalBytes)}",
                    style = CistaMonoTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                job.statusMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (job.status == BatchStatus.PAUSED) {
                OutlinedButton(onClick = onResume) { Text("Reanudar") }
            } else if (job.status == BatchStatus.COMPLETED) {
                Text("Listo", style = MaterialTheme.typography.labelLarge, color = ext.statusBackedUpFg)
            }
        }
    }
}
