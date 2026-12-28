package com.cista.app.ui.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cista.app.R
import com.cista.app.core.Formatters
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.GalleryFilter
import com.cista.app.ui.components.MediaThumbCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    viewModel: CistaViewModel,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenMedia: (String) -> Unit
) {
    val items by viewModel.filteredMedia.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val config by viewModel.config.collectAsState()
    val activeBucket by viewModel.activeBucketFilter.collectAsState()
    val activeVirtualAlbumId by viewModel.activeVirtualAlbumId.collectAsState()
    val virtualAlbums by viewModel.virtualAlbums.collectAsState()

    var showSearch by remember { mutableStateOf(false) }
    var showAddToAlbumDialog by remember { mutableStateOf(false) }
    val selectionMode = selectedIds.isNotEmpty()

    val albumScopeTitle = remember(activeBucket, activeVirtualAlbumId, virtualAlbums) {
        when {
            activeBucket != null -> activeBucket
            activeVirtualAlbumId != null -> virtualAlbums.firstOrNull { it.id == activeVirtualAlbumId }?.name ?: "Colección"
            else -> null
        }
    }

    val groupedByDate = remember(items) {
        items.groupBy { Formatters.formatDateSectionHeader(it.dateTaken) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (selectionMode) {
            TopAppBar(
                title = { Text("${selectedIds.size} seleccionados", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = viewModel::clearSelection) {
                        Icon(Icons.Default.Close, contentDescription = "Cancelar selección")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::selectAllVisible) {
                        Icon(Icons.Default.SelectAll, contentDescription = "Seleccionar todo")
                    }
                    IconButton(onClick = { viewModel.enqueueSelectedUploadBatch() }) {
                        Icon(Icons.Default.CloudUpload, contentDescription = "Respaldar lote")
                    }
                    IconButton(onClick = { showAddToAlbumDialog = true }) {
                        Icon(Icons.Default.Collections, contentDescription = "Añadir a colección")
                    }
                    IconButton(onClick = viewModel::favoriteSelected) {
                        Icon(Icons.Default.FavoriteBorder, contentDescription = "Favorito")
                    }
                    IconButton(onClick = { viewModel.moveToTrash(selectedIds.toList()) }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Mover a papelera")
                    }
                }
            )
        } else {
            TopAppBar(
                title = {
                    if (albumScopeTitle != null) {
                        Text(albumScopeTitle, fontWeight = FontWeight.Bold)
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_cista_dragonfly),
                                contentDescription = "Logo de Cista.",
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = "Cista.",
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (albumScopeTitle != null) {
                        IconButton(onClick = viewModel::clearAlbumScope) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        showSearch = !showSearch
                        if (!showSearch) viewModel.setSearchQuery("")
                    }) {
                        Icon(if (showSearch) Icons.Default.Close else Icons.Default.Search, contentDescription = "Buscar")
                    }
                    IconButton(onClick = viewModel::refreshDeviceGallery) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar galería")
                    }
                }
            )
        }

        if (isScanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Buscar por nombre, cámara, etiqueta o carpeta…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        if (!config.isConfigured) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Conecta tu respaldo en Telegram", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Configura tu bot privado en 3 pasos sencillos para empezar a subir lotes.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = onOpenOnboarding) {
                        Text("Conectar")
                    }
                }
            }
        }

        if (!hasMediaPermission) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Permiso de galería necesario", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Para mostrar tus fotos y videos del teléfono junto a tus respaldos de Telegram, concede acceso a la galería.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = onRequestMediaPermission) {
                        Text("Permitir acceso a fotos y videos")
                    }
                }
            }
        }

        // Quick filter chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(GalleryFilter.entries) { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { viewModel.setFilter(filter) },
                    label = { Text(filter.label) }
                )
            }
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Text("No hay fotos ni videos aquí", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Cambia el filtro superior o actualiza para cargar los elementos del teléfono y de Telegram.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                groupedByDate.forEach { (sectionTitle, sectionItems) ->
                    item(key = "header_$sectionTitle", span = { GridItemSpan(3) }) {
                        Text(
                            text = sectionTitle,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp)
                        )
                    }
                    items(sectionItems, key = { it.id }) { media: MediaItemEntity ->
                        val isSelected = media.id in selectedIds
                        MediaThumbCard(
                            item = media,
                            isSelected = isSelected,
                            selectionMode = selectionMode,
                            onClick = {
                                if (selectionMode) viewModel.toggleSelection(media.id)
                                else onOpenMedia(media.id)
                            },
                            onLongClick = { viewModel.toggleSelection(media.id) },
                            onRequestCloudThumb = { viewModel.ensureCloudThumbnail(media) }
                        )
                    }
                }
            }
        }
    }

    if (showAddToAlbumDialog) {
        var newAlbumName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddToAlbumDialog = false },
            title = { Text("Añadir a una colección") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    virtualAlbums.forEach { album ->
                        TextButton(
                            onClick = {
                                viewModel.addSelectedToVirtualAlbum(album.id)
                                showAddToAlbumDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(album.name, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = newAlbumName,
                        onValueChange = { newAlbumName = it },
                        label = { Text("O crear nueva colección") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newAlbumName.isNotBlank(),
                    onClick = {
                        viewModel.createVirtualAlbum(newAlbumName, selectedIds.toList())
                        viewModel.clearSelection()
                        showAddToAlbumDialog = false
                    }
                ) {
                    Text("Crear y añadir")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddToAlbumDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
