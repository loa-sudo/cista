package com.cista.app.ui.settings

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cista.app.core.Formatters
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.theme.StatusBackedUp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: CistaViewModel,
    onOpenOnboarding: () -> Unit,
    onRequestFreeUpSpace: (List<MediaItemEntity>) -> Unit
) {
    val config by viewModel.config.collectAsState()
    val freeable by viewModel.freeableMedia.collectAsState()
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
            // Telegram connection card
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

            // Free up space card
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
                                "Puedes liberar ${Formatters.formatBytes(freeableBytes)} borrando del teléfono ${freeable.size} foto(s)/video(s) que ya están respaldados y verificados en Telegram."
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

            // Toggles
            item {
                SettingsToggleRow(
                    icon = Icons.Default.Wifi,
                    title = "Respaldo automático (solo Wi-Fi)",
                    subtitle = "Sube en segundo plano fotos y videos nuevos cuando estés en Wi-Fi y con buena batería.",
                    checked = config.autoBackupWifiEnabled,
                    onCheckedChange = viewModel::setAutoBackupWifi
                )
            }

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

            // Local preview cache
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
