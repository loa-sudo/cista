package com.cista.app.ui.albums

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cista.app.core.Formatters
import com.cista.app.data.local.SyncState
import com.cista.app.domain.TrashDeletionScope
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.GalleryFilter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(
    viewModel: CistaViewModel,
    onNavigateToGallery: () -> Unit
) {
    val allMedia by viewModel.allMedia.collectAsState()
    val trashed by viewModel.trashedMedia.collectAsState()
    val deviceAlbums by viewModel.deviceAlbums.collectAsState()
    val virtualAlbums by viewModel.virtualAlbums.collectAsState()
    val albumLinks by viewModel.albumLinks.collectAsState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showTrashSheet by remember { mutableStateOf(false) }
    var showEmptyTrashScopeDialog by remember { mutableStateOf(false) }

    val favCount = remember(allMedia) { allMedia.count { it.isFavorite } }
    val cloudOnlyCount = remember(allMedia) { allMedia.count { it.syncState == SyncState.CLOUD_ONLY } }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Álbumes y colecciones", fontWeight = FontWeight.Bold) })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Nueva colección")
            }
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text("Accesos rápidos", style = MaterialTheme.typography.titleMedium)
            }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SmartCollectionTile(
                        title = "Favoritos",
                        subtitle = "$favCount elem.",
                        icon = Icons.Default.Favorite,
                        onClick = {
                            viewModel.clearAlbumScope()
                            viewModel.setFilter(GalleryFilter.FAVORITES)
                            onNavigateToGallery()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SmartCollectionTile(
                        title = "Solo nube",
                        subtitle = "$cloudOnlyCount elem.",
                        icon = Icons.Default.Cloud,
                        onClick = {
                            viewModel.clearAlbumScope()
                            viewModel.setFilter(GalleryFilter.CLOUD_ONLY)
                            onNavigateToGallery()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SmartCollectionTile(
                        title = "Papelera",
                        subtitle = "${trashed.size} elem.",
                        icon = Icons.Default.DeleteOutline,
                        onClick = { showTrashSheet = true },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text("Colecciones virtuales", style = MaterialTheme.typography.titleMedium)
            }

            if (virtualAlbums.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Crea colecciones virtuales (como \"Viaje 2026\" o \"Familia\") para organizar fotos del teléfono y de Telegram en un mismo lugar sin duplicar archivos.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(virtualAlbums, key = { it.id }) { album ->
                    val count = albumLinks.count { it.albumId == album.id }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.setFilter(GalleryFilter.ALL)
                                viewModel.openVirtualAlbum(album.id)
                                onNavigateToGallery()
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.Collections, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(album.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "$count elementos",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.deleteVirtualAlbum(album.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar colección")
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text("Carpetas del teléfono", style = MaterialTheme.typography.titleMedium)
            }

            items(deviceAlbums, key = { it.bucketName }) { folder ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.setFilter(GalleryFilter.ALL)
                            viewModel.openDeviceAlbum(folder.bucketName)
                            onNavigateToGallery()
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(folder.bucketName, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${folder.itemCount} elementos · ${Formatters.formatBytes(folder.totalBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Nueva colección virtual") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre de la colección") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.createVirtualAlbum(name)
                        showCreateDialog = false
                    }
                ) { Text("Crear") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showTrashSheet) {
        ModalBottomSheet(onDismissRequest = { showTrashSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                    Text("La papelera está vacía.", modifier = Modifier.padding(vertical = 16.dp))
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                viewModel.restoreFromTrash(trashed.map { it.id })
                                showTrashSheet = false
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurar todo")
                        }
                        Button(
                            onClick = { showEmptyTrashScopeDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                Text(item.fileName, maxLines = 1, fontWeight = FontWeight.Medium)
                                Text(
                                    Formatters.formatBytes(item.sizeBytes),
                                    style = MaterialTheme.typography.labelMedium,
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
private fun SmartCollectionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
