package com.cista.app.ui.gallery

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.domain.search.DateFilterPreset
import com.cista.app.domain.search.SizeFilterPreset
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.QuickGalleryChip
import com.cista.app.ui.components.CistaDragonflyMark
import com.cista.app.ui.components.CistaIcons
import com.cista.app.ui.components.MediaThumbCard
import com.cista.app.ui.theme.CistaRadii
import com.cista.app.ui.theme.CistaThemeDefaults
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GalleryScreen(
    viewModel: CistaViewModel,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenMedia: (String) -> Unit,
    onRequestFreeUpSpace: (List<MediaItemEntity>) -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val ext = CistaThemeDefaults.colors

    val items by viewModel.filteredMedia.collectAsStateWithLifecycle()
    val gallerySections by viewModel.gallerySections.collectAsStateWithLifecycle()
    val allMedia by viewModel.allMedia.collectAsStateWithLifecycle()
    val quickChip by viewModel.quickChip.collectAsStateWithLifecycle()
    val advFilters by viewModel.advancedFilters.collectAsStateWithLifecycle()
    val searchQueryInput by viewModel.searchQueryInput.collectAsStateWithLifecycle()
    val showSearch by viewModel.showSearchBar.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val virtualAlbums by viewModel.virtualAlbums.collectAsStateWithLifecycle()
    val availableFormats by viewModel.availableFormats.collectAsStateWithLifecycle()
    val analyzedCount by viewModel.analyzedCount.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.visualAnalysisProgress.collectAsStateWithLifecycle()

    var showFiltersSheet by remember { mutableStateOf(false) }
    var showAddToAlbumDialog by remember { mutableStateOf(false) }
    var showSelectionMenu by remember { mutableStateOf(false) }
    var showZoomBadge by remember { mutableStateOf(false) }
    var isFastScrolling by remember { mutableStateOf(false) }
    var fastScrollLabel by remember { mutableStateOf("") }
    var fastScrollTrackHeight by remember { mutableFloatStateOf(1f) }
    var dragThumbFraction by remember { mutableFloatStateOf(0f) }
    var scrollJob by remember { mutableStateOf<Job?>(null) }

    val selectionMode = selectedIds.isNotEmpty()
    val columns = config.gridColumns.coerceIn(2, 5)
    val coroutineScope = rememberCoroutineScope()

    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = viewModel.savedGalleryScrollIndex,
        initialFirstVisibleItemScrollOffset = viewModel.savedGalleryScrollOffset
    )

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

    val flatGridLabels = remember(gallerySections) {
        buildList(capacity = gallerySections.sumOf { it.items.size + 1 }) {
            gallerySections.forEach { section ->
                add(section.header)
                repeat(section.items.size) { add(section.header) }
            }
        }
    }

    val thumbFraction by remember(flatGridLabels.size) {
        derivedStateOf {
            if (isFastScrolling) {
                dragThumbFraction
            } else {
                val total = (flatGridLabels.size - 1).coerceAtLeast(1)
                (gridState.firstVisibleItemIndex.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    val selectedMediaList = remember(items, selectedIds) {
        if (selectedIds.isEmpty()) emptyList() else items.filter { it.id in selectedIds }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (selectionMode) {
            // Compact selection bar sized cleanly for 360dp phones
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                title = { Text("${selectedIds.size} sel.", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = viewModel::clearSelection) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancelar selección")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.enqueueSelectedUploadBatch() }) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = "Subir a Telegram")
                    }
                    IconButton(onClick = { showAddToAlbumDialog = true }) {
                        Icon(Icons.Rounded.Collections, contentDescription = "Añadir a colección")
                    }
                    IconButton(onClick = { viewModel.moveToTrash(selectedIds.toList()) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Mover a papelera")
                    }
                    Box {
                        IconButton(onClick = { showSelectionMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Más acciones")
                        }
                        DropdownMenu(
                            expanded = showSelectionMenu,
                            onDismissRequest = { showSelectionMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Descargar seleccionados") },
                                leadingIcon = { Icon(Icons.Rounded.CloudDownload, contentDescription = null) },
                                onClick = {
                                    showSelectionMenu = false
                                    viewModel.enqueueSelectedDownloadBatch()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Compartir") },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    showSelectionMenu = false
                                    val uris = selectedMediaList.mapNotNull { it.localUri?.let(Uri::parse) }
                                    if (uris.isEmpty()) {
                                        viewModel.showMessage("Primero descarga los archivos de la nube para compartirlos.")
                                    } else {
                                        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "*/*"
                                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                                            val clip = ClipData.newRawUri("Cista", uris.first())
                                            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                                            clipData = clip
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching { context.startActivity(Intent.createChooser(intent, "Compartir")) }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Liberar espacio local") },
                                leadingIcon = { Icon(Icons.Rounded.CleaningServices, contentDescription = null) },
                                onClick = {
                                    showSelectionMenu = false
                                    val freeable = selectedMediaList.filter { it.hasLocalCopy && it.isInCloud && it.verifiedAt != null }
                                    if (freeable.isEmpty()) {
                                        viewModel.showMessage("Ninguno de los seleccionados está verificado en Telegram.")
                                    } else {
                                        onRequestFreeUpSpace(freeable)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Marcar Corazón") },
                                leadingIcon = { Icon(Icons.Rounded.Favorite, contentDescription = null, tint = ext.dsiHeart) },
                                onClick = {
                                    showSelectionMenu = false
                                    viewModel.applyDsiMarkToSelected(DsiMark.HEART)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Marcar Trébol") },
                                leadingIcon = { Icon(CistaIcons.CloverFilled, contentDescription = null, tint = ext.dsiClover) },
                                onClick = {
                                    showSelectionMenu = false
                                    viewModel.applyDsiMarkToSelected(DsiMark.CLOVER)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Marcar Estrella") },
                                leadingIcon = { Icon(Icons.Rounded.Star, contentDescription = null, tint = ext.dsiStar) },
                                onClick = {
                                    showSelectionMenu = false
                                    viewModel.applyDsiMarkToSelected(DsiMark.STAR)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Quitar marca") },
                                onClick = {
                                    showSelectionMenu = false
                                    viewModel.applyDsiMarkToSelected(DsiMark.NONE)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Seleccionar visibles (${items.size})") },
                                leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                onClick = {
                                    showSelectionMenu = false
                                    viewModel.selectAllVisible()
                                }
                            )
                        }
                    }
                }
            )
        } else {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CistaDragonflyMark(
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = "Cista.",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.setShowSearchBar(!showSearch) }) {
                        Icon(
                            if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Buscar"
                        )
                    }
                    IconButton(onClick = { showFiltersSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (advFilters.activeFilterCount > 0) {
                                    Badge { Text("${advFilters.activeFilterCount}") }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.FilterList, contentDescription = "Filtros avanzados")
                        }
                    }
                    IconButton(onClick = viewModel::refreshDeviceGallery) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Actualizar galería")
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
                value = searchQueryInput,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Buscar archivo, cámara, color, etiqueta o escena…") },
                singleLine = true,
                shape = RoundedCornerShape(CistaRadii.card),
                trailingIcon = {
                    if (searchQueryInput.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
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
                shape = RoundedCornerShape(CistaRadii.card),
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
                        Text(
                            "Conecta tu respaldo en Telegram",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "Configura tu bot privado en 3 pasos sencillos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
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
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(CistaRadii.card),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Permiso de galería necesario", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Concede acceso para mostrar tus fotos y videos del teléfono junto a tus respaldos de Telegram.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onRequestMediaPermission) {
                        Text("Permitir acceso")
                    }
                }
            }
        }

        // Vector-only quick chips including Nintendo DSi marks
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(QuickGalleryChip.entries) { chip ->
                FilterChip(
                    selected = quickChip == chip,
                    onClick = { viewModel.setQuickChip(chip) },
                    leadingIcon = when (chip) {
                        QuickGalleryChip.HEART -> {
                            { Icon(Icons.Rounded.Favorite, contentDescription = null, tint = ext.dsiHeart, modifier = Modifier.size(16.dp)) }
                        }
                        QuickGalleryChip.CLOVER -> {
                            { Icon(CistaIcons.CloverFilled, contentDescription = null, tint = ext.dsiClover, modifier = Modifier.size(16.dp)) }
                        }
                        QuickGalleryChip.STAR -> {
                            { Icon(Icons.Rounded.Star, contentDescription = null, tint = ext.dsiStar, modifier = Modifier.size(16.dp)) }
                        }
                        else -> null
                    },
                    label = { Text(chip.label) },
                    shape = RoundedCornerShape(CistaRadii.pill)
                )
            }
        }

        if (advFilters.activeFilterCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${advFilters.activeFilterCount} filtro(s) · ${items.size} resultado(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = viewModel::clearAllFilters) {
                    Text("Limpiar")
                }
            }
        }

        if (gallerySections.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Text("No hay fotos ni videos con estos filtros", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Prueba quitando algún filtro o pulsa Actualizar.",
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
                val thumbPx = when (columns) {
                    2 -> 540
                    3 -> 360
                    4 -> 270
                    else -> 220
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(start = 10.dp, end = 22.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gallerySections.forEach { section ->
                        item(
                            key = "header_${section.dateKey}",
                            span = { GridItemSpan(columns) },
                            contentType = "date_header"
                        ) {
                            val sectionIds = remember(section.items) { section.items.map { it.id } }
                            val allInSectionSelected = sectionIds.isNotEmpty() && sectionIds.all { it in selectedIds }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = section.header,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                TextButton(
                                    onClick = { viewModel.toggleSelectGroup(sectionIds) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (allInSectionSelected) "Quitar (${section.items.size})" else "Seleccionar",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                        items(
                            items = section.items,
                            key = { it.id },
                            contentType = { "media_thumb" }
                        ) { media ->
                            MediaThumbCard(
                                item = media,
                                isSelected = media.id in selectedIds,
                                selectionMode = selectionMode,
                                thumbTargetPx = thumbPx,
                                onClick = {
                                    if (selectionMode) {
                                        viewModel.toggleSelection(media.id)
                                    } else {
                                        viewModel.savedGalleryScrollIndex = gridState.firstVisibleItemIndex
                                        viewModel.savedGalleryScrollOffset = gridState.firstVisibleItemScrollOffset
                                        onOpenMedia(media.id)
                                    }
                                },
                                onLongClick = { viewModel.toggleSelection(media.id) }
                            )
                        }
                    }
                }

                // Real moving Fast-Scroll thumb + tracking date bubble with conflated scroll Job
                if (flatGridLabels.size > 18) {
                    val thumbHeightPx = with(density) { 44.dp.toPx() }
                    val usableTrackPx = (fastScrollTrackHeight - thumbHeightPx).coerceAtLeast(1f)
                    val thumbOffsetY = (thumbFraction * usableTrackPx).roundToInt()

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(28.dp)
                            .padding(vertical = 20.dp)
                            .onSizeChanged { fastScrollTrackHeight = it.height.toFloat().coerceAtLeast(1f) }
                            .pointerInput(flatGridLabels) {
                                detectVerticalDragGestures(
                                    onDragStart = { offset ->
                                        isFastScrolling = true
                                        val frac = (offset.y / fastScrollTrackHeight).coerceIn(0f, 1f)
                                        dragThumbFraction = frac
                                        val targetIndex = (frac * (flatGridLabels.size - 1)).toInt()
                                        fastScrollLabel = flatGridLabels.getOrElse(targetIndex) { "" }
                                        scrollJob?.cancel()
                                        scrollJob = coroutineScope.launch { gridState.scrollToItem(targetIndex) }
                                    },
                                    onVerticalDrag = { change, _ ->
                                        change.consume()
                                        val frac = (change.position.y / fastScrollTrackHeight).coerceIn(0f, 1f)
                                        dragThumbFraction = frac
                                        val targetIndex = (frac * (flatGridLabels.size - 1)).toInt()
                                        fastScrollLabel = flatGridLabels.getOrElse(targetIndex) { "" }
                                        scrollJob?.cancel()
                                        scrollJob = coroutineScope.launch { gridState.scrollToItem(targetIndex) }
                                    },
                                    onDragEnd = { isFastScrolling = false },
                                    onDragCancel = { isFastScrolling = false }
                                )
                            }
                    ) {
                        // Subtle rail
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = 5.dp)
                                .width(3.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(CistaRadii.pill))
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        )
                        // Moving draggable thumb
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset { IntOffset(x = 0, y = thumbOffsetY) }
                                .padding(end = 2.dp)
                                .width(if (isFastScrolling) 10.dp else 7.dp)
                                .height(44.dp)
                                .clip(RoundedCornerShape(CistaRadii.pill))
                                .background(
                                    if (isFastScrolling) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline
                                )
                        )
                    }

                    // Date bubble tracking the moving thumb position
                    if (isFastScrolling && fastScrollLabel.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = RoundedCornerShape(CistaRadii.pill),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 20.dp, end = 38.dp)
                                .offset { IntOffset(x = 0, y = thumbOffsetY) }
                        ) {
                            Text(
                                text = fastScrollLabel,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                if (showZoomBadge) {
                    Surface(
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shape = RoundedCornerShape(CistaRadii.pill),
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
                    Text("Filtros y búsqueda", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = viewModel::clearAllFilters) { Text("Limpiar") }
                }

                Text("Fecha", style = MaterialTheme.typography.titleSmall)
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

                Text("Tamaño de archivo", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SizeFilterPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = advFilters.sizePreset == preset,
                            onClick = { viewModel.setSizePreset(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                }

                if (availableFormats.isNotEmpty()) {
                    Text("Formato", style = MaterialTheme.typography.titleSmall)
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

                Text("Marcador DSi", style = MaterialTheme.typography.titleSmall)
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
                            leadingIcon = {
                                val icon = when (mark) {
                                    DsiMark.HEART -> Icons.Rounded.Favorite
                                    DsiMark.CLOVER -> CistaIcons.CloverFilled
                                    else -> Icons.Rounded.Star
                                }
                                val tint = when (mark) {
                                    DsiMark.HEART -> ext.dsiHeart
                                    DsiMark.CLOVER -> ext.dsiClover
                                    else -> ext.dsiStar
                                }
                                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(mark.label) }
                        )
                    }
                }

                Text("Color dominante", style = MaterialTheme.typography.titleSmall)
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
                                    .size(36.dp)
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
                                        Icons.Rounded.Check,
                                        contentDescription = bucket.label,
                                        tint = if (bucket == DominantColorBucket.WHITE || bucket == DominantColorBucket.YELLOW) Color.Black else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(bucket.label, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                OutlinedTextField(
                    value = advFilters.cameraQuery,
                    onValueChange = { q -> viewModel.updateFilters { it.copy(cameraQuery = q) } },
                    label = { Text("Cámara o modelo (ej. Pixel, Samsung)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider()

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(CistaRadii.card)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.ImageSearch, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Análisis visual sin conexión", style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            text = if (analysisProgress.isRunning) {
                                "Analizando ${analysisProgress.processed}/${analysisProgress.total}: ${analysisProgress.currentFileName.orEmpty()}"
                            } else {
                                "Analizadas $analyzedCount de ${allMedia.size}. Solo corre bajo demanda para cuidar la batería."
                            },
                            style = MaterialTheme.typography.bodySmall,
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
                            ) { Text("Pausar análisis") }
                        } else {
                            Button(
                                onClick = viewModel::startOnDemandVisualAnalysis,
                                enabled = analyzedCount < allMedia.size,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (analyzedCount < allMedia.size) "Analizar galería ahora"
                                    else "Galería al día"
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
                ) { Text("Crear y añadir") }
            },
            dismissButton = {
                TextButton(onClick = { showAddToAlbumDialog = false }) { Text("Cancelar") }
            }
        )
    }
}
