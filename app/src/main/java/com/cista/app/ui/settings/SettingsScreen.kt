package com.cista.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cista.app.core.Formatters
import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.AppearanceMode
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.TelegramConfig
import com.cista.app.domain.batch.BackupScheduleWindow
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.components.ThemePreviewCard
import com.cista.app.ui.theme.CistaMonoTextStyle
import com.cista.app.ui.theme.CistaRadii
import com.cista.app.ui.theme.CistaThemeDefaults
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: CistaViewModel,
    onOpenOnboarding: () -> Unit,
    onRequestFreeUpSpace: (List<MediaItemEntity>) -> Unit
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val freeable by viewModel.freeableMedia.collectAsStateWithLifecycle()
    val deviceAlbums by viewModel.deviceAlbums.collectAsStateWithLifecycle()
    val stats by viewModel.storageStats.collectAsStateWithLifecycle()
    val allMedia by viewModel.allMedia.collectAsStateWithLifecycle()
    val analyzedCount by viewModel.analyzedCount.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.visualAnalysisProgress.collectAsStateWithLifecycle()

    val systemDark = isSystemInDarkTheme()
    val darkPreview = when (config.appearanceMode) {
        AppearanceMode.DARK -> true
        AppearanceMode.LIGHT -> false
        AppearanceMode.SYSTEM -> systemDark
    }

    var showFreeSpaceDialog by remember { mutableStateOf(false) }
    var editingStartTime by remember { mutableStateOf<Boolean?>(null) } // true=start, false=end
    var cacheBytes by remember { mutableLongStateOf(viewModel.previewCacheSizeBytes()) }
    var hdPreviewBytes by remember { mutableLongStateOf(viewModel.hdPreviewsSizeBytes()) }

    val freeableBytes = remember(freeable) { freeable.sumOf { it.sizeBytes } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Ajustes", style = MaterialTheme.typography.headlineLarge) }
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
            // 1. Storage summary
            item {
                Card(
                    shape = RoundedCornerShape(CistaRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Resumen de almacenamiento", style = MaterialTheme.typography.titleMedium)
                        }
                        val totalFootprint = (stats.phoneBytes + stats.telegramBytes).coerceAtLeast(1L)
                        val backedUpRatio = (stats.telegramBytes.toFloat() / totalFootprint.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { backedUpRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatColumn("Teléfono", Formatters.formatBytes(stats.phoneBytes), "${stats.phoneCount} elem.")
                            StatColumn("Telegram", Formatters.formatBytes(stats.telegramBytes), "${stats.telegramCount} elem.")
                            StatColumn("Liberable", Formatters.formatBytes(stats.freeableBytes), "${stats.freeableCount} elem.")
                        }
                    }
                }
            }

            // 2. Appearance & 7 WCAG-verified Theme Preview Cards
            item {
                Card(
                    shape = RoundedCornerShape(CistaRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Temas y apariencia", style = MaterialTheme.typography.titleMedium)
                        }

                        // 2-column theme swatch card grid
                        val presets = CistaThemePreset.entries
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            presets.chunked(2).forEach { rowPresets ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowPresets.forEach { preset ->
                                        ThemePreviewCard(
                                            preset = preset,
                                            darkPreview = darkPreview || preset == CistaThemePreset.OLED_NIGHT && config.appearanceMode != AppearanceMode.LIGHT,
                                            selected = config.themePreset == preset,
                                            onClick = { viewModel.setThemePreset(preset) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowPresets.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AppearanceMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = config.appearanceMode == mode,
                                    onClick = { viewModel.setAppearanceMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, AppearanceMode.entries.size)
                                ) {
                                    Text(mode.label)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Columnas en cuadrícula", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(2, 3, 4, 5).forEach { cols ->
                                    FilterChip(
                                        selected = config.gridColumns == cols,
                                        onClick = { viewModel.setGridColumns(cols) },
                                        label = { Text("$cols") }
                                    )
                                }
                            }
                        }

                        HorizontalDivider()

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.ViewCarousel, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Vista predeterminada de álbumes", style = MaterialTheme.typography.titleSmall)
                        }
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AlbumViewMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = config.albumDefaultViewMode == mode,
                                    onClick = { viewModel.setAlbumDefaultViewMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, AlbumViewMode.entries.size)
                                ) {
                                    Text(mode.label)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Textura sutil en Modo Mesa", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Desactivada automáticamente en Noche OLED.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = config.mesaBackdropTextureEnabled,
                                onCheckedChange = viewModel::setMesaBackdropTextureEnabled
                            )
                        }
                    }
                }
            }

            // 3. Persistent Cloud-Only HD Previews & LRU Budget
            item {
                Card(
                    shape = RoundedCornerShape(CistaRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.PhotoSizeSelectLarge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Vistas previas en la nube", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Guardar vista previa nítida (~900 px WebP)", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Permite seguir viendo tus fotos con claridad aunque las borres del teléfono.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = config.hdCloudPreviewsEnabled,
                                onCheckedChange = viewModel::setHdCloudPreviewsEnabled
                            )
                        }
                        if (config.hdCloudPreviewsEnabled) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Límite para vistas previas HD", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${config.hdPreviewBudgetMb} MB",
                                        style = CistaMonoTextStyle,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = config.hdPreviewBudgetMb.toFloat(),
                                    onValueChange = { viewModel.setHdPreviewBudgetMb(it.roundToInt()) },
                                    valueRange = TelegramConfig.MIN_HD_PREVIEW_BUDGET_MB.toFloat()..TelegramConfig.MAX_HD_PREVIEW_BUDGET_MB.toFloat(),
                                    steps = 7
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "HD: ${Formatters.formatBytes(hdPreviewBytes)} · Caché: ${Formatters.formatBytes(cacheBytes)}",
                                style = CistaMonoTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    enabled = hdPreviewBytes > 0L,
                                    onClick = {
                                        viewModel.clearHdPreviews()
                                        hdPreviewBytes = 0L
                                    }
                                ) { Text("Limpiar HD") }
                                TextButton(
                                    enabled = cacheBytes > 0L,
                                    onClick = {
                                        viewModel.clearPreviewCache()
                                        cacheBytes = 0L
                                    }
                                ) { Text("Limpiar caché") }
                            }
                        }
                    }
                }
            }

            // 4. Scheduled Auto-Backup by Folders & Compose M3 TimePicker
            item {
                Card(
                    shape = RoundedCornerShape(CistaRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Respaldo automático", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Retoma automáticamente donde quedó si se interrumpe.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = config.autoBackupWifiEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.updateAutoBackupSettings { it.copy(autoBackupWifiEnabled = enabled) }
                                    viewModel.showMessage(
                                        if (enabled) "Respaldo automático activado."
                                        else "Respaldo automático desactivado."
                                    )
                                }
                            )
                        }

                        if (config.autoBackupWifiEnabled) {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Franja horaria", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (config.autoBackupScheduleEnabled) {
                                            "De ${BackupScheduleWindow.formatMinutes(config.autoBackupStartMinutes)} a ${BackupScheduleWindow.formatMinutes(config.autoBackupEndMinutes)}."
                                        } else {
                                            "Activo a cualquier hora del día."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = config.autoBackupScheduleEnabled,
                                    onCheckedChange = { enabled ->
                                        viewModel.updateAutoBackupSettings { it.copy(autoBackupScheduleEnabled = enabled) }
                                    }
                                )
                            }

                            if (config.autoBackupScheduleEnabled) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = { editingStartTime = true },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Desde: ${BackupScheduleWindow.formatMinutes(config.autoBackupStartMinutes)}")
                                    }
                                    OutlinedButton(
                                        onClick = { editingStartTime = false },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Hasta: ${BackupScheduleWindow.formatMinutes(config.autoBackupEndMinutes)}")
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("Solo con conexión Wi-Fi")
                                }
                                Switch(
                                    checked = config.autoBackupWifiOnly,
                                    onCheckedChange = { wifi ->
                                        viewModel.updateAutoBackupSettings { it.copy(autoBackupWifiOnly = wifi) }
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("Solo mientras el teléfono carga")
                                }
                                Switch(
                                    checked = config.autoBackupChargingOnly,
                                    onCheckedChange = { charging ->
                                        viewModel.updateAutoBackupSettings { it.copy(autoBackupChargingOnly = charging) }
                                    }
                                )
                            }

                            if (deviceAlbums.isNotEmpty()) {
                                Text("Carpetas incluidas", style = MaterialTheme.typography.titleSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = config.autoBackupFolders.isEmpty(),
                                        onClick = viewModel::clearAutoBackupFolders,
                                        label = { Text("Todas") }
                                    )
                                    deviceAlbums.take(14).forEach { folder ->
                                        FilterChip(
                                            selected = folder.bucketName in config.autoBackupFolders,
                                            onClick = { viewModel.toggleAutoBackupFolder(folder.bucketName) },
                                            label = { Text(folder.bucketName) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Telegram Connection Card
            item {
                Card(
                    shape = RoundedCornerShape(CistaRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                if (config.isConfigured) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = if (config.isConfigured) CistaThemeDefaults.colors.statusBackedUpFg
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (config.isConfigured) "Conectado a Telegram" else "Telegram no configurado",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                if (config.isConfigured) {
                                    Text(
                                        "@${config.botUsername} → ${config.chatTitle}" +
                                            (config.selectedTopicName?.let { " · #$it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (config.lastIndexSyncAt != null) {
                            Text(
                                "Último índice fijado: ${Formatters.formatTimestamp(config.lastIndexSyncAt!!)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.resetOnboardingWithCurrentConfig()
                                    onOpenOnboarding()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.SettingsEthernet, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (config.isConfigured) "Configurar" else "Conectar")
                            }
                            if (config.isConfigured) {
                                OutlinedButton(
                                    onClick = viewModel::syncIndexNow,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Fijar índice")
                                }
                            }
                        }

                        if (config.isConfigured) {
                            TextButton(onClick = viewModel::restoreIndexNow) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Restaurar catálogo desde el mensaje fijado")
                            }
                        }
                    }
                }
            }

            // 6. Free Up Space Card
            item {
                Card(
                    shape = RoundedCornerShape(CistaRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("Liberar espacio del teléfono", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Text(
                            if (freeable.isEmpty()) {
                                "Solo se incluyen fotos y videos ya verificados en Telegram."
                            } else {
                                "Puedes liberar ${Formatters.formatBytes(freeableBytes)} borrando ${freeable.size} copia(s) local(es) ya verificadas en Telegram."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Button(
                            enabled = freeable.isNotEmpty(),
                            onClick = { showFreeSpaceDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Liberar ${Formatters.formatBytes(freeableBytes)}")
                        }
                    }
                }
            }

            // 7. On-demand Visual Analyzer
            item {
                Card(
                    shape = RoundedCornerShape(CistaRadii.card),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.ImageSearch, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Búsqueda por color y reconocimiento visual", style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            text = if (analysisProgress.isRunning) {
                                "Analizando ${analysisProgress.processed}/${analysisProgress.total}…"
                            } else {
                                "Analizadas $analyzedCount de ${allMedia.size} fotos/videos (100% sin conexión)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (analysisProgress.isRunning) {
                            OutlinedButton(onClick = viewModel::stopOnDemandVisualAnalysis) {
                                Text("Pausar análisis")
                            }
                        } else {
                            OutlinedButton(
                                enabled = analyzedCount < allMedia.size,
                                onClick = viewModel::startOnDemandVisualAnalysis
                            ) {
                                Text(if (analyzedCount < allMedia.size) "Analizar galería ahora" else "Galería al día")
                            }
                        }
                    }
                }
            }

            // 8. Privacy toggles
            item {
                SettingsToggleRow(
                    icon = Icons.Rounded.LocationOn,
                    title = "Incluir coordenadas GPS en Telegram",
                    subtitle = "Desactivado por defecto para proteger tu privacidad.",
                    checked = config.includeGpsInCaption,
                    onCheckedChange = viewModel::setIncludeGps
                )
            }

            item {
                SettingsToggleRow(
                    icon = Icons.Rounded.Fingerprint,
                    title = "Bloqueo con huella o PIN",
                    subtitle = "Solicita verificación del teléfono al abrir Cista.",
                    checked = config.biometricLockEnabled,
                    onCheckedChange = viewModel::setBiometricLock
                )
            }
        }
    }

    editingStartTime?.let { isStart ->
        val initialMinutes = if (isStart) config.autoBackupStartMinutes else config.autoBackupEndMinutes
        val pickerState = rememberTimePickerState(
            initialHour = initialMinutes / 60,
            initialMinute = initialMinutes % 60,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { editingStartTime = null },
            title = { Text(if (isStart) "Hora de inicio" else "Hora de fin") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(onClick = {
                    val minutes = pickerState.hour * 60 + pickerState.minute
                    viewModel.updateAutoBackupSettings {
                        if (isStart) it.copy(autoBackupStartMinutes = minutes)
                        else it.copy(autoBackupEndMinutes = minutes)
                    }
                    editingStartTime = null
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { editingStartTime = null }) { Text("Cancelar") }
            }
        )
    }

    if (showFreeSpaceDialog) {
        AlertDialog(
            onDismissRequest = { showFreeSpaceDialog = false },
            title = { Text("¿Liberar ${Formatters.formatBytes(freeableBytes)}?") },
            text = {
                Text(
                    "Se eliminarán del teléfono los ${freeable.size} archivos ya verificados en Telegram. " +
                        "Seguirás viéndolos como vistas previas en Cista. y podrás descargarlos cuando quieras."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFreeSpaceDialog = false
                        onRequestFreeUpSpace(freeable)
                    }
                ) { Text("Continuar") }
            },
            dismissButton = {
                TextButton(onClick = { showFreeSpaceDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun StatColumn(title: String, primaryValue: String, subValue: String) {
    Column {
        Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(primaryValue, style = CistaMonoTextStyle.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
        Text(subValue, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(CistaRadii.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .padding(14.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
