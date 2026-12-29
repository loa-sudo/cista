package com.cista.app.ui.settings

import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Wifi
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cista.app.core.Formatters
import com.cista.app.data.local.AppearanceMode
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.domain.batch.BackupScheduleWindow
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.theme.StatusBackedUp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: CistaViewModel,
    onOpenOnboarding: () -> Unit,
    onRequestFreeUpSpace: (List<MediaItemEntity>) -> Unit
) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsState()
    val freeable by viewModel.freeableMedia.collectAsState()
    val deviceAlbums by viewModel.deviceAlbums.collectAsState()
    val stats by viewModel.storageStats.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val analyzedCount by viewModel.analyzedCount.collectAsState()
    val analysisProgress by viewModel.visualAnalysisProgress.collectAsState()

    var showFreeSpaceDialog by remember { mutableStateOf(false) }
    var cacheBytes by remember { mutableLongStateOf(viewModel.previewCacheSizeBytes()) }

    val freeableBytes = remember(freeable) { freeable.sumOf { it.sizeBytes } }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Ajustes", fontWeight = FontWeight.Bold) })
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
            // 1. Visual Storage Summary Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Resumen de almacenamiento", fontWeight = FontWeight.Bold)
                        }
                        val totalFootprint = (stats.phoneBytes + stats.telegramBytes).coerceAtLeast(1L)
                        val backedUpRatio = (stats.telegramBytes.toFloat() / totalFootprint.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { backedUpRatio },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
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

            // 2. Appearance & 5 Theme Presets Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Temas y apariencia", fontWeight = FontWeight.Bold)
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CistaThemePreset.entries.forEach { preset ->
                                val selected = config.themePreset == preset
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { viewModel.setThemePreset(preset) }
                                        .padding(6.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.previewHex))
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                shape = CircleShape
                                            )
                                    ) {
                                        if (selected) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = preset.label,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        preset.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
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
                    }
                }
            }

            // 3. Scheduled Auto-Backup by Folders & Time Range Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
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
                                Icon(Icons.Default.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Respaldo automático programado", fontWeight = FontWeight.Bold)
                                    Text(
                                        "Retoma automáticamente donde quedó si se interrumpe.",
                                        style = MaterialTheme.typography.labelMedium,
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

                            // Time range toggle & pickers
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Limitar a una franja horaria", fontWeight = FontWeight.Medium)
                                    Text(
                                        if (config.autoBackupScheduleEnabled) {
                                            "Activo de ${BackupScheduleWindow.formatMinutes(config.autoBackupStartMinutes)} a ${BackupScheduleWindow.formatMinutes(config.autoBackupEndMinutes)}. Al llegar la hora fin termina el archivo en curso y pausa el resto."
                                        } else {
                                            "Activo a cualquier hora del día."
                                        },
                                        style = MaterialTheme.typography.labelMedium,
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
                                        onClick = {
                                            val h = config.autoBackupStartMinutes / 60
                                            val m = config.autoBackupStartMinutes % 60
                                            TimePickerDialog(context, { _, hour, min ->
                                                viewModel.updateAutoBackupSettings {
                                                    it.copy(autoBackupStartMinutes = hour * 60 + min)
                                                }
                                            }, h, m, true).show()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Desde: ${BackupScheduleWindow.formatMinutes(config.autoBackupStartMinutes)}")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val h = config.autoBackupEndMinutes / 60
                                            val m = config.autoBackupEndMinutes % 60
                                            TimePickerDialog(context, { _, hour, min ->
                                                viewModel.updateAutoBackupSettings {
                                                    it.copy(autoBackupEndMinutes = hour * 60 + min)
                                                }
                                            }, h, m, true).show()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Hasta: ${BackupScheduleWindow.formatMinutes(config.autoBackupEndMinutes)}")
                                    }
                                }
                            }

                            // Conditions: Wi-Fi only & Charging only
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                    Icon(Icons.Default.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("Solo mientras el teléfono carga")
                                }
                                Switch(
                                    checked = config.autoBackupChargingOnly,
                                    onCheckedChange = { charging ->
                                        viewModel.updateAutoBackupSettings { it.copy(autoBackupChargingOnly = charging) }
                                    }
                                )
                            }

                            // Exact folder selection for automatic backups
                            if (deviceAlbums.isNotEmpty()) {
                                Text("Carpetas a respaldar automáticamente", fontWeight = FontWeight.Medium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = config.autoBackupFolders.isEmpty(),
                                        onClick = viewModel::clearAutoBackupFolders,
                                        label = { Text("Todas las carpetas") }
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

            // 4. Telegram Connection Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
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
                                if (config.isConfigured) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                contentDescription = null,
                                tint = if (config.isConfigured) StatusBackedUp else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (config.isConfigured) "Conectado a Telegram" else "Telegram no configurado",
                                    fontWeight = FontWeight.Bold
                                )
                                if (config.isConfigured) {
                                    Text(
                                        "@${config.botUsername} → ${config.chatTitle}" +
                                            (config.selectedTopicName?.let { " · #$it" } ?: ""),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (config.lastIndexSyncAt != null) {
                            Text(
                                "Último índice fijado: ${Formatters.formatTimestamp(config.lastIndexSyncAt!!)}",
                                style = MaterialTheme.typography.labelMedium,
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
                                Icon(Icons.Default.SettingsEthernet, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (config.isConfigured) "Configurar" else "Conectar")
                            }
                            if (config.isConfigured) {
                                OutlinedButton(
                                    onClick = viewModel::syncIndexNow,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Fijar índice")
                                }
                            }
                        }

                        if (config.isConfigured) {
                            TextButton(onClick = viewModel::restoreIndexNow) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Restaurar catálogo desde el mensaje fijado")
                            }
                        }
                    }
                }
            }

            // 5. Free Up Space Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null)
                            Text("Liberar espacio del teléfono", fontWeight = FontWeight.Bold)
                        }
                        Text(
                            if (freeable.isEmpty()) {
                                "No hay copias locales pendientes de liberar. Solo se incluyen fotos y videos ya verificados en Telegram."
                            } else {
                                "Puedes liberar ${Formatters.formatBytes(freeableBytes)} borrando del teléfono ${freeable.size} foto(s)/video(s) ya verificados en Telegram."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(
                            enabled = freeable.isNotEmpty(),
                            onClick = { showFreeSpaceDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Liberar ${Formatters.formatBytes(freeableBytes)} ahora")
                        }
                    }
                }
            }

            // 6. On-demand Offline Visual Search Analyzer Card
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Búsqueda por color y reconocimiento visual", fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = if (analysisProgress.isRunning) {
                                "Analizando ${analysisProgress.processed}/${analysisProgress.total}…"
                            } else {
                                "Analizadas $analyzedCount de ${allMedia.size} fotos/videos (100% offline, solo bajo demanda)."
                            },
                            style = MaterialTheme.typography.labelMedium,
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

            // 7. Privacy toggles
            item {
                SettingsToggleRow(
                    icon = Icons.Default.LocationOn,
                    title = "Incluir coordenadas GPS en Telegram",
                    subtitle = "Desactivado por defecto para proteger tu privacidad al subir fotos.",
                    checked = config.includeGpsInCaption,
                    onCheckedChange = viewModel::setIncludeGps
                )
            }

            item {
                SettingsToggleRow(
                    icon = Icons.Default.Fingerprint,
                    title = "Bloqueo con huella o PIN",
                    subtitle = "Pide tu huella, rostro o PIN del teléfono al abrir Cista.",
                    checked = config.biometricLockEnabled,
                    onCheckedChange = viewModel::setBiometricLock
                )
            }

            // 8. Local preview cache
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Caché de vistas previas", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Ocupa ${Formatters.formatBytes(cacheBytes)} en este dispositivo.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            enabled = cacheBytes > 0L,
                            onClick = {
                                viewModel.clearPreviewCache()
                                cacheBytes = viewModel.previewCacheSizeBytes()
                            }
                        ) { Text("Limpiar") }
                    }
                }
            }
        }
    }

    if (showFreeSpaceDialog) {
        AlertDialog(
            onDismissRequest = { showFreeSpaceDialog = false },
            title = { Text("¿Liberar ${Formatters.formatBytes(freeableBytes)}?") },
            text = {
                Text(
                    "Se eliminarán de este teléfono únicamente los ${freeable.size} archivos ya verificados en Telegram. Seguirás viéndolos en tu galería de Cista. con el ícono de nube y podrás descargarlos cuando quieras.\n\nAndroid te pedirá una confirmación final de seguridad."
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
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(primaryValue, fontWeight = FontWeight.Bold)
        Text(subValue, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
