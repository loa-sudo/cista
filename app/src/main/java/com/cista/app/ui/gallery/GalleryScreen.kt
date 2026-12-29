package com.cista.app.ui.gallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cista.app.R
import com.cista.app.core.Formatters
import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.domain.search.DateFilterPreset
import com.cista.app.domain.search.SizeFilterPreset
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.QuickGalleryChip
import com.cista.app.ui.components.MediaThumbCard
import com.cista.app.ui.theme.DsiCloverColor
import com.cista.app.ui.theme.DsiHeartColor
import com.cista.app.ui.theme.DsiStarColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GalleryScreen(
    viewModel: CistaViewModel,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenMedia: (String) -> Unit
) {
    val items by viewModel.filteredMedia.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val quickChip by viewModel.quickChip.collectAsState()
    val advFilters by viewModel.advancedFilters.collectAsState()
    val showSearch by viewModel.showSearchBar.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val config by viewModel.config.collectAsState()
    val activeBucket by viewModel.activeBucketFilter.collectAsState()
    val activeVirtualAlbumId by viewModel.activeVirtualAlbumId.collectAsState()
    val virtualAlbums by viewModel.virtualAlbums.collectAsState()
    val availableFormats by viewModel.availableFormats.collectAsState()
    val analyzedCount by viewModel.analyzedCount.collectAsState()
    val analysisProgress by viewModel.visualAnalysisProgress.collectAsState()

    var showFiltersSheet by remember { mutableStateOf(false) }
    var showAddToAlbumDialog by remember { mutableStateOf(false) }
    var showZoomBadge by remember { mutableStateOf(false) }
    var isFastScrolling by remember { mutableStateOf(false) }
    var fastScrollLabel by remember { mutableStateOf("") }
    var fastScrollTrackHeight by remember { mutableFloatStateOf(1f) }
    var fastScrollThumbFraction by remember { mutableFloatStateOf(0f) }

    val selectionMode = selectedIds.isNotEmpty()
    val columns = config.gridColumns.coerceIn(2, 5)
    val coroutineScope = rememberCoroutineScope()

    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = viewModel.savedGalleryScrollIndex,
        initialFirstVisibleItemScrollOffset = viewModel.savedGalleryScrollOffset
    )

    // Continuously persist scroll offset so returning from viewer or minimizing never loses place
    DisposableEffect(gridState) {
        onDispose {
            viewModel.savedGalleryScrollIndex = gridState.firstVisibleItemIndex
            viewModel.savedGalleryScrollOffset = gridState.firstVisibleItemScrollOffset
        }
    }

    LaunchedEffect(showZoomBadge) {
        if (showZoomBadge) {
            delay(1200L)
            showZoomBadge = false
        }
    }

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

    // Flat index -> section title mapping for fast-scroll date bubble
    val flatGridLabels = remember(groupedByDate) {
        buildList {
            groupedByDate.forEach { (section, sectionItems) ->
                add(section)
                repeat(sectionItems.size) { add(section) }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (selectionMode) {
            TopAppBar(
                title = { Text("${selectedIds.size} sel.", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = viewModel::clearSelection) {
                        Icon(Icons.Default.Close, contentDescription = "Cancelar selección")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.applyDsiMarkToSelected(DsiMark.HEART) }) {
                        Icon(Icons.Default.Favorite, contentDescription = "Marcar Corazón", tint = DsiHeartColor)
                    }
                    IconButton(onClick = { viewModel.applyDsiMarkToSelected(DsiMark.CLOVER) }) {
                        Icon(Icons.Default.Eco, contentDescription = "Marcar Trébol", tint = DsiCloverColor)
                    }
                    IconButton(onClick = { viewModel.applyDsiMarkToSelected(DsiMark.STAR) }) {
                        Icon(Icons.Default.Star, contentDescription = "Marcar Estrella", tint = DsiStarColor)
                    }
                    IconButton(onClick = { viewModel.enqueueSelectedUploadBatch() }) {
                        Icon(Icons.Default.CloudUpload, contentDescription = "Respaldar lote")
                    }
                    IconButton(onClick = { showAddToAlbumDialog = true }) {
                        Icon(Icons.Default.Collections, contentDescription = "Añadir a colección")
                    }
                    IconButton(onClick = { viewModel.moveToTrash(selectedIds.toList()) }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Mover a papelera")
                    }
                }
            )
            // Compact helper row for select all / clear marks
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = viewModel::selectAllVisible) {
                    Icon(Icons.Default.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Seleccionar visibles (${items.size})")
                }
                TextButton(onClick = { viewModel.applyDsiMarkToSelected(DsiMark.NONE) }) {
                    Text("Quitar marca DSi")
                }
            }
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
                    IconButton(onClick = { viewModel.setShowSearchBar(!showSearch) }) {
                        Icon(if (showSearch) Icons.Default.Close else Icons.Default.Search, contentDescription = "Buscar")
                    }
                    IconButton(onClick = { showFiltersSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (advFilters.activeFilterCount > 0) {
                                    Badge { Text("${advFilters.activeFilterCount}") }
                                }
                            }
                        ) {
                            Icon(Icons.Default.FilterList, contentDescription = "Filtros avanzados")
                        }
                    }
                    IconButton(onClick = viewModel::refreshDeviceGallery) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar galería")
                    }
                }
            )
        }

        if (isScanning || analysisProgress.isRunning) {
            LinearProgressIndicator(
                progress = {
                    if (analysisProgress.isRunning && analysisProgress.total > 0) {
                        analysisProgress.processed.toFloat() / analysisProgress.total.toFloat()
                    } else 0.5f
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        AnimatedVisibility(visible = showSearch) {
            OutlinedTextField(
                value = advFilters.query,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Buscar archivo, cámara, color, etiqueta o escena (ej. playa, perro)…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                trailingIcon = {
                    if (advFilters.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Limpiar búsqueda")
                        }
                    }
                },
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

        // Quick chips including Nintendo DSi marks
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(QuickGalleryChip.entries) { chip ->
                FilterChip(
                    selected = quickChip == chip,
                    onClick = { viewModel.setQuickChip(chip) },
                    label = { Text(chip.label) }
                )
            }
        }

        // Active advanced filters summary strip
        if (advFilters.activeFilterCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${advFilters.activeFilterCount} filtro(s) activo(s) · ${items.size} resultado(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = viewModel::clearAllFilters) {
                    Text("Limpiar filtros")
                }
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
                    Text("No hay fotos ni videos con estos filtros", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Prueba quitando algún filtro o pulsa Actualizar para refrescar tu galería.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (advFilters.activeFilterCount > 0 || quickChip != QuickGalleryChip.ALL) {
                        OutlinedButton(onClick = viewModel::clearAllFilters) {
                            Text("Mostrar toda la galería")
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(columns) {
                        // Two-finger pinch-to-zoom between 2..5 columns without interfering with 1-finger scroll
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var cumulativeZoom = 1f
                            var handledStep = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount == 0) break
                                if (pressedCount >= 2) {
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        cumulativeZoom *= zoom
                                        event.changes.forEach { it.consume() }
                                        if (!handledStep && cumulativeZoom > 1.22f && columns > 2) {
                                            viewModel.setGridColumns(columns - 1)
                                            showZoomBadge = true
                                            handledStep = true
                                        } else if (!handledStep && cumulativeZoom < 0.80f && columns < 5) {
                                            viewModel.setGridColumns(columns + 1)
                                            showZoomBadge = true
                                            handledStep = true
                                        }
                                    }
                                }
                            }
                        }
                    }
            ) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(start = 10.dp, end = 20.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    groupedByDate.forEach { (sectionTitle, sectionItems) ->
                        item(key = "header_$sectionTitle", span = { GridItemSpan(columns) }) {
                            val sectionIds = remember(sectionItems) { sectionItems.map { it.id } }
                            val allInSectionSelected = sectionIds.isNotEmpty() && sectionIds.all { it in selectedIds }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = sectionTitle,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                TextButton(
                                    onClick = { viewModel.toggleSelectGroup(sectionIds) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (allInSectionSelected) "Quitar (${sectionItems.size})" else "Seleccionar",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                        items(sectionItems, key = { it.id }) { media: MediaItemEntity ->
                            val isSelected = media.id in selectedIds
                            MediaThumbCard(
                                item = media,
                                isSelected = isSelected,
                                selectionMode = selectionMode,
                                onClick = {
                                    if (selectionMode) {
                                        viewModel.toggleSelection(media.id)
                                    } else {
                                        viewModel.savedGalleryScrollIndex = gridState.firstVisibleItemIndex
                                        viewModel.savedGalleryScrollOffset = gridState.firstVisibleItemScrollOffset
                                        onOpenMedia(media.id)
                                    }
                                },
                                onLongClick = { viewModel.toggleSelection(media.id) },
                                onRequestCloudThumb = { viewModel.ensureCloudThumbnail(media) }
                            )
                        }
                    }
                }

                // Right-edge Fast-Scroll bar with floating Month/Year bubble
                if (flatGridLabels.size > 18) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(28.dp)
                            .padding(vertical = 24.dp)
                            .onSizeChanged { fastScrollTrackHeight = it.height.toFloat().coerceAtLeast(1f) }
                            .pointerInput(flatGridLabels) {
                                detectVerticalDragGestures(
                                    onDragStart = { offset ->
                                        isFastScrolling = true
                                        val frac = (offset.y / fastScrollTrackHeight).coerceIn(0f, 1f)
                                        fastScrollThumbFraction = frac
                                        val targetIndex = (frac * (flatGridLabels.size - 1)).toInt()
                                        fastScrollLabel = flatGridLabels.getOrElse(targetIndex) { "" }
                                        coroutineScope.launch { gridState.scrollToItem(targetIndex) }
                                    },
                                    onVerticalDrag = { change, _ ->
                                        change.consume()
                                        val frac = (change.position.y / fastScrollTrackHeight).coerceIn(0f, 1f)
                                        fastScrollThumbFraction = frac
                                        val targetIndex = (frac * (flatGridLabels.size - 1)).toInt()
                                        fastScrollLabel = flatGridLabels.getOrElse(targetIndex) { "" }
                                        coroutineScope.launch { gridState.scrollToItem(targetIndex) }
                                    },
                                    onDragEnd = { isFastScrolling = false },
                                    onDragCancel = { isFastScrolling = false }
                                )
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 3.dp)
                                .width(4.dp)
                                .fillMaxHeight(0.85f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        )
                    }
                }

                // Floating Fast-Scroll Date Bubble
                if (isFastScrolling && fastScrollLabel.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 38.dp)
                    ) {
                        Text(
                            text = fastScrollLabel,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                // Pinch-zoom column density feedback pill
                if (showZoomBadge) {
                    Surface(
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                    ) {
                        Text(
                            text = "Cuadrícula: $columns columnas",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }

    // Advanced Search & Filters Bottom Sheet
    if (showFiltersSheet) {
        ModalBottomSheet(onDismissRequest = { showFiltersSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Filtros y búsqueda inteligente", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = viewModel::clearAllFilters) { Text("Limpiar") }
                }

                // Date filter
                Text("Fecha", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        DateFilterPreset.ANY,
                        DateFilterPreset.TODAY,
                        DateFilterPreset.LAST_7_DAYS,
                        DateFilterPreset.LAST_30_DAYS,
                        DateFilterPreset.THIS_YEAR
                    ).forEach { preset ->
                        FilterChip(
                            selected = advFilters.datePreset == preset,
                            onClick = { viewModel.setDatePreset(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                // Size filter
                Text("Tamaño de archivo", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SizeFilterPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = advFilters.sizePreset == preset,
                            onClick = { viewModel.setSizePreset(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                // Format filter
                if (availableFormats.isNotEmpty()) {
                    Text("Formato", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        availableFormats.forEach { fmt ->
                            FilterChip(
                                selected = fmt in advFilters.formats,
                                onClick = { viewModel.toggleFormatFilter(fmt) },
                                label = { Text(fmt) }
                            )
                        }
                    }
                }

                // Nintendo DSi exclusive mark filter
                Text("Marcador Nintendo DSi", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = advFilters.dsiMark == null,
                        onClick = { viewModel.updateFilters { it.copy(dsiMark = null) } },
                        label = { Text("Cualquiera") }
                    )
                    listOf(DsiMark.HEART, DsiMark.CLOVER, DsiMark.STAR).forEach { mark ->
                        FilterChip(
                            selected = advFilters.dsiMark == mark,
                            onClick = {
                                viewModel.updateFilters {
                                    it.copy(dsiMark = if (it.dsiMark == mark) null else mark)
                                }
                            },
                            label = { Text("${mark.emoji} ${mark.label}") }
                        )
                    }
                }

                // Dominant color palette filter
                Text("Color dominante", fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DominantColorBucket.entries.forEach { bucket ->
                        val chosen = advFilters.colorBucket == bucket
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable {
                                viewModel.setColorFilter(if (chosen) null else bucket)
                            }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(bucket.swatchHex))
                                    .border(
                                        width = if (chosen) 3.dp else 1.dp,
                                        color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                            ) {
                                if (chosen) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = bucket.label,
                                        tint = if (bucket == DominantColorBucket.WHITE || bucket == DominantColorBucket.YELLOW) Color.Black else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(bucket.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Camera search
                OutlinedTextField(
                    value = advFilters.cameraQuery,
                    onValueChange = { q -> viewModel.updateFilters { it.copy(cameraQuery = q) } },
                    label = { Text("Cámara o modelo (ej. iPhone, Samsung, Pixel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider()

                // Strictly On-Demand Offline Visual Recognition + Color Analyzer Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Análisis visual offline (colores + escenas)", fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            text = if (analysisProgress.isRunning) {
                                "Analizando ${analysisProgress.processed}/${analysisProgress.total}: ${analysisProgress.currentFileName.orEmpty()}"
                            } else {
                                "Analizadas $analyzedCount de ${allMedia.size} fotos/videos. Solo corre cuando tú lo pides para cuidar la batería."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (analysisProgress.isRunning && analysisProgress.total > 0) {
                            LinearProgressIndicator(
                                progress = { analysisProgress.processed.toFloat() / analysisProgress.total.toFloat() },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = viewModel::stopOnDemandVisualAnalysis,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Pausar análisis")
                            }
                        } else {
                            Button(
                                onClick = viewModel::startOnDemandVisualAnalysis,
                                enabled = analyzedCount < allMedia.size,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (analyzedCount < allMedia.size) "Analizar galería ahora (offline)"
                                    else "Toda la galería está analizada"
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = { showFiltersSheet = false },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Ver ${items.size} resultado(s)")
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
