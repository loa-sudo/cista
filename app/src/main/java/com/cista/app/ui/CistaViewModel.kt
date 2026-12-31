package com.cista.app.ui

import android.app.PendingIntent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cista.app.core.AppContainer
import com.cista.app.core.Formatters
import com.cista.app.core.HumanError
import com.cista.app.core.HumanErrorMapper
import com.cista.app.data.local.AlbumMediaCrossRef
import com.cista.app.data.local.AlbumViewMode
import com.cista.app.data.local.AppearanceMode
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchJobEntity
import com.cista.app.data.local.BatchSessionEntity
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.data.local.DeviceAlbumSummary
import com.cista.app.data.local.DominantColorBucket
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.TelegramConfig
import com.cista.app.data.local.VirtualAlbumEntity
import com.cista.app.data.local.VirtualAlbumSummary
import com.cista.app.data.media.LegacyDeleteResult
import com.cista.app.data.media.VisualAnalysisProgress
import com.cista.app.data.telegram.ConnectionCheckResult
import com.cista.app.data.telegram.DetectedChat
import com.cista.app.data.telegram.RestoreSummary
import com.cista.app.domain.AlbumStripBuilder
import com.cista.app.domain.AlbumStripSlot
import com.cista.app.domain.TrashDeletionScope
import com.cista.app.domain.batch.BatchPlanner
import com.cista.app.domain.batch.BatchSelectionCriteria
import com.cista.app.domain.batch.PlannedBatch
import com.cista.app.domain.search.AdvancedSearchFilters
import com.cista.app.domain.search.DateFilterPreset
import com.cista.app.domain.search.SizeFilterPreset
import com.cista.app.domain.search.VisualSearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

enum class MainNavTab {
    GALLERY,
    ALBUMS,
    BATCHES,
    SETTINGS
}

enum class QuickGalleryChip(val label: String) {
    ALL("Todos"),
    PHOTOS("Fotos"),
    VIDEOS("Videos"),
    LOCAL_ONLY("Teléfono"),
    IN_CLOUD("Respaldados"),
    CLOUD_ONLY("Solo nube"),
    HEART("Corazón"),
    CLOVER("Trébol"),
    STAR("Estrella")
}

@Immutable
data class StorageStats(
    val phoneBytes: Long = 0L,
    val phoneCount: Int = 0,
    val telegramBytes: Long = 0L,
    val telegramCount: Int = 0,
    val freeableBytes: Long = 0L,
    val freeableCount: Int = 0
)

@Immutable
data class GallerySection(
    val header: String,
    val dateKey: Long,
    val items: List<MediaItemEntity>
)

@Immutable
sealed interface ActiveAlbumScope {
    data object None : ActiveAlbumScope

    data class DeviceFolder(val bucketName: String) : ActiveAlbumScope

    data class VirtualAlbum(val albumId: String, val name: String) : ActiveAlbumScope

    val title: String
        get() = when (this) {
            None -> ""
            is DeviceFolder -> bucketName
            is VirtualAlbum -> name
        }
}

@Immutable
data class OnboardingUiState(
    val step: Int = 1,
    val tokenInput: String = "",
    val validatedBotUsername: String? = null,
    val isValidatingToken: Boolean = false,
    val isDetectingChats: Boolean = false,
    val detectedChats: List<DetectedChat> = emptyList(),
    val selectedChatId: String = "",
    val selectedChatTitle: String = "",
    val selectedChatType: String = "",
    val selectedChatIsForum: Boolean = false,
    val selectedTopicId: Int? = null,
    val selectedTopicName: String? = null,
    val isTestingConnection: Boolean = false,
    val connectionResult: ConnectionCheckResult? = null,
    val isRestoringIndex: Boolean = false,
    val restoreSummary: RestoreSummary? = null,
    val error: HumanError? = null
)

@Immutable
data class ViewerTransferState(
    val isLoading: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val error: HumanError? = null
)

@Immutable
data class AlbumBackupTarget(
    val title: String,
    val bucketName: String? = null,
    val virtualAlbumId: String? = null,
    val pendingItems: List<MediaItemEntity>,
    val totalPendingBytes: Long,
    val estimatedBatches: Int
)

@OptIn(FlowPreview::class)
class CistaViewModel(private val container: AppContainer) : ViewModel() {

    private val mediaDao = container.database.mediaDao()
    private val albumDao = container.database.albumDao()
    private val batchDao = container.database.batchDao()
    private val batchSessionDao = container.database.batchSessionDao()

    val config: StateFlow<TelegramConfig> = container.configStore.config
    val allMedia: StateFlow<List<MediaItemEntity>> = mediaDao.observeActiveMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trashedMedia: StateFlow<List<MediaItemEntity>> = mediaDao.observeTrashedMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val deviceAlbums: StateFlow<List<DeviceAlbumSummary>> = mediaDao.observeDeviceAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val virtualAlbums: StateFlow<List<VirtualAlbumEntity>> = albumDao.observeAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val virtualAlbumSummaries: StateFlow<List<VirtualAlbumSummary>> = albumDao.observeVirtualAlbumSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val albumLinks: StateFlow<List<AlbumMediaCrossRef>> = albumDao.observeAllLinks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val batchJobs: StateFlow<List<BatchJobEntity>> = batchDao.observeJobs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val activeBatchJob: StateFlow<BatchJobEntity?> = batchDao.observeActiveJob()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val allSessions: StateFlow<List<BatchSessionEntity>> = batchSessionDao.observeAllSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val activeSession: StateFlow<BatchSessionEntity?> = batchSessionDao.observeActiveSession()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val freeableMedia: StateFlow<List<MediaItemEntity>> = mediaDao.observeFreeableLocalMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val visualAnalysisProgress: StateFlow<VisualAnalysisProgress> = container.visualAnalyzer.progress

    // --- Navigation & Scroll state preserved across minimize / rotation / viewer exit ---
    private val _currentTab = MutableStateFlow(MainNavTab.GALLERY)
    val currentTab: StateFlow<MainNavTab> = _currentTab.asStateFlow()

    private val _showOnboarding = MutableStateFlow(!container.configStore.config.value.isConfigured)
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    private val _viewerMediaId = MutableStateFlow<String?>(null)
    val viewerMediaId: StateFlow<String?> = _viewerMediaId.asStateFlow()

    private val _viewerUsesAlbumScope = MutableStateFlow(false)
    val viewerUsesAlbumScope: StateFlow<Boolean> = _viewerUsesAlbumScope.asStateFlow()

    private val _isUnlocked = MutableStateFlow(!container.configStore.config.value.biometricLockEnabled)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _activeAlbumScope = MutableStateFlow<ActiveAlbumScope>(ActiveAlbumScope.None)
    val activeAlbumScope: StateFlow<ActiveAlbumScope> = _activeAlbumScope.asStateFlow()

    var savedGalleryScrollIndex: Int = 0
    var savedGalleryScrollOffset: Int = 0
    private var hasScannedOnce: Boolean = false

    // --- Search, Filters & Selection ---
    private val _quickChip = MutableStateFlow(QuickGalleryChip.ALL)
    val quickChip: StateFlow<QuickGalleryChip> = _quickChip.asStateFlow()

    private val _advancedFilters = MutableStateFlow(AdvancedSearchFilters())
    val advancedFilters: StateFlow<AdvancedSearchFilters> = _advancedFilters.asStateFlow()

    private val _searchQueryInput = MutableStateFlow("")
    val searchQueryInput: StateFlow<String> = _searchQueryInput.asStateFlow()

    private val _showSearchBar = MutableStateFlow(false)
    val showSearchBar: StateFlow<Boolean> = _showSearchBar.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedIds: StateFlow<Set<String>> = _selectedIds.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _onboarding = MutableStateFlow(OnboardingUiState())
    val onboarding: StateFlow<OnboardingUiState> = _onboarding.asStateFlow()

    private val _viewerTransferByMediaId = MutableStateFlow<Map<String, ViewerTransferState>>(emptyMap())
    val viewerTransferByMediaId: StateFlow<Map<String, ViewerTransferState>> = _viewerTransferByMediaId.asStateFlow()

    // VM-scoped pending items across Activity recreation during Android 11+ delete dialog
    private val _pendingFreeSpaceItems = MutableStateFlow<List<MediaItemEntity>>(emptyList())
    val pendingFreeSpaceItems: StateFlow<List<MediaItemEntity>> = _pendingFreeSpaceItems.asStateFlow()

    init {
        viewModelScope.launch {
            _searchQueryInput
                .debounce(180)
                .distinctUntilChanged()
                .collect { q ->
                    if (_advancedFilters.value.query != q) {
                        _advancedFilters.value = _advancedFilters.value.copy(query = q)
                    }
                }
        }
    }

    val mediaByIdMap: StateFlow<Map<String, MediaItemEntity>> = allMedia
        .map { list -> list.associateBy { it.id } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val availableFormats: StateFlow<List<String>> = allMedia
        .map { list ->
            list.map { VisualSearchEngine.normalizeFormat(it.formatExtension) }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val analyzedCount: StateFlow<Int> = allMedia
        .map { list -> list.count { it.analyzedAt != null } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val storageStats: StateFlow<StorageStats> = combine(allMedia, freeableMedia) { all, freeable ->
        var phoneBytes = 0L
        var phoneCount = 0
        var telegramBytes = 0L
        var telegramCount = 0
        for (item in all) {
            if (item.hasLocalCopy) {
                phoneBytes += item.sizeBytes
                phoneCount++
            }
            if (item.isInCloud) {
                telegramBytes += item.sizeBytes
                telegramCount++
            }
        }
        StorageStats(
            phoneBytes = phoneBytes,
            phoneCount = phoneCount,
            telegramBytes = telegramBytes,
            telegramCount = telegramCount,
            freeableBytes = freeable.sumOf { it.sizeBytes },
            freeableCount = freeable.size
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageStats())

    val filteredMedia: StateFlow<List<MediaItemEntity>> = combine(
        allMedia,
        quickChip,
        advancedFilters
    ) { items, chip, adv ->
        val combined = adv.copy(
            mediaType = when (chip) {
                QuickGalleryChip.PHOTOS -> MediaType.PHOTO
                QuickGalleryChip.VIDEOS -> MediaType.VIDEO
                else -> adv.mediaType
            },
            onlyLocal = chip == QuickGalleryChip.LOCAL_ONLY || adv.onlyLocal,
            onlyInCloud = chip == QuickGalleryChip.IN_CLOUD || adv.onlyInCloud,
            onlyCloudOnly = chip == QuickGalleryChip.CLOUD_ONLY || adv.onlyCloudOnly,
            dsiMark = when (chip) {
                QuickGalleryChip.HEART -> DsiMark.HEART
                QuickGalleryChip.CLOVER -> DsiMark.CLOVER
                QuickGalleryChip.STAR -> DsiMark.STAR
                else -> adv.dsiMark
            }
        )
        VisualSearchEngine.filter(items = items, filters = combined)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val gallerySections: StateFlow<List<GallerySection>> = filteredMedia
        .map { items ->
            if (items.isEmpty()) return@map emptyList()
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val grouped = linkedMapOf<LocalDate, MutableList<MediaItemEntity>>()
            for (item in items) {
                val date = Instant.ofEpochMilli(item.dateTaken).atZone(zone).toLocalDate()
                grouped.getOrPut(date) { mutableListOf() }.add(item)
            }
            grouped.map { (date, list) ->
                GallerySection(
                    header = Formatters.formatDateSectionHeader(
                        epochMillis = list.first().dateTaken,
                        now = today,
                        zoneId = zone
                    ),
                    dateKey = date.toEpochDay(),
                    items = list
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albumDetailItems: StateFlow<List<MediaItemEntity>> = combine(
        allMedia,
        activeAlbumScope,
        albumLinks
    ) { items, scope, links ->
        when (scope) {
            ActiveAlbumScope.None -> emptyList()
            is ActiveAlbumScope.DeviceFolder -> items.filter { it.bucketName == scope.bucketName }
            is ActiveAlbumScope.VirtualAlbum -> {
                val allowed = links.asSequence()
                    .filter { it.albumId == scope.albumId }
                    .map { it.mediaId }
                    .toHashSet()
                items.filter { it.id in allowed }
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albumStripSlots: StateFlow<List<AlbumStripSlot>> = albumDetailItems
        .map { items -> AlbumStripBuilder.build(items) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- Navigation helpers ---

    fun selectTab(tab: MainNavTab) {
        _currentTab.value = tab
    }

    fun openViewer(mediaId: String, fromAlbumScope: Boolean = false) {
        _viewerUsesAlbumScope.value = fromAlbumScope
        _viewerMediaId.value = mediaId
    }

    fun closeViewer() {
        _viewerMediaId.value = null
    }

    fun openDeviceAlbum(bucketName: String) {
        _activeAlbumScope.value = ActiveAlbumScope.DeviceFolder(bucketName)
        _currentTab.value = MainNavTab.ALBUMS
    }

    fun openVirtualAlbum(albumId: String, name: String) {
        _activeAlbumScope.value = ActiveAlbumScope.VirtualAlbum(albumId, name)
        _currentTab.value = MainNavTab.ALBUMS
    }

    fun closeAlbumDetail() {
        _activeAlbumScope.value = ActiveAlbumScope.None
    }

    fun openOnboarding() {
        resetOnboardingWithCurrentConfig()
        _showOnboarding.value = true
    }

    fun closeOnboarding() {
        _showOnboarding.value = false
    }

    fun markUnlocked() {
        _isUnlocked.value = true
    }

    fun setShowSearchBar(visible: Boolean) {
        _showSearchBar.value = visible
        if (!visible) {
            _searchQueryInput.value = ""
            _advancedFilters.value = _advancedFilters.value.copy(query = "")
        }
    }

    fun scanDeviceGalleryIfNeeded() {
        if (hasScannedOnce) return
        hasScannedOnce = true
        refreshDeviceGallery()
    }

    fun refreshDeviceGallery() {
        viewModelScope.launch {
            _isScanning.value = true
            runCatching { container.scanner.syncDeviceGallery() }
                .onFailure { showMessage("No se pudo leer la galería del dispositivo.") }
            _isScanning.value = false
        }
    }

    // --- Filter & Search ---

    fun setQuickChip(chip: QuickGalleryChip) {
        _quickChip.value = chip
    }

    fun applyQuickFilterAndOpenGallery(chip: QuickGalleryChip) {
        _quickChip.value = chip
        _activeAlbumScope.value = ActiveAlbumScope.None
        _currentTab.value = MainNavTab.GALLERY
    }

    fun setSearchQuery(query: String) {
        _searchQueryInput.value = query
    }

    fun updateFilters(transform: (AdvancedSearchFilters) -> AdvancedSearchFilters) {
        _advancedFilters.value = transform(_advancedFilters.value)
    }

    fun clearAllFilters() {
        _quickChip.value = QuickGalleryChip.ALL
        _searchQueryInput.value = ""
        _advancedFilters.value = AdvancedSearchFilters()
    }

    fun toggleFormatFilter(format: String) {
        val norm = VisualSearchEngine.normalizeFormat(format)
        updateFilters { f ->
            val next = if (norm in f.formats) f.formats - norm else f.formats + norm
            f.copy(formats = next)
        }
    }

    fun setColorFilter(bucket: DominantColorBucket?) {
        updateFilters { it.copy(colorBucket = bucket) }
    }

    fun setDatePreset(preset: DateFilterPreset) {
        updateFilters { it.copy(datePreset = preset) }
    }

    fun setSizePreset(preset: SizeFilterPreset) {
        updateFilters { it.copy(sizePreset = preset) }
    }

    fun startOnDemandVisualAnalysis() {
        container.visualAnalyzer.startOnDemandAnalysis()
        showMessage("Analizando colores y conceptos visuales sin conexión…")
    }

    fun stopOnDemandVisualAnalysis() {
        container.visualAnalyzer.stopAnalysis()
        showMessage("Análisis visual pausado.")
    }

    // --- Selection ---

    fun toggleSelection(mediaId: String) {
        _selectedIds.value = _selectedIds.value.let { current ->
            if (mediaId in current) current - mediaId else current + mediaId
        }
    }

    fun toggleSelectGroup(ids: List<String>) {
        if (ids.isEmpty()) return
        val current = _selectedIds.value
        val allSelected = ids.all { it in current }
        _selectedIds.value = if (allSelected) current - ids.toSet() else current + ids
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun selectAllVisible() {
        _selectedIds.value = filteredMedia.value.map { it.id }.toSet()
    }

    // --- Exclusive Nintendo DSi Marks ---

    fun toggleDsiMark(item: MediaItemEntity, targetMark: DsiMark) {
        val next = if (item.effectiveMark == targetMark) DsiMark.NONE else targetMark
        viewModelScope.launch {
            mediaDao.setDsiMark(item.id, next, next == DsiMark.HEART)
        }
    }

    fun applyDsiMarkToSelected(mark: DsiMark) {
        val ids = _selectedIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            mediaDao.setDsiMarkBatch(ids, mark)
            clearSelection()
            val label = if (mark == DsiMark.NONE) "Marca quitada" else "${mark.label} aplicado"
            showMessage("$label a ${ids.size} elemento(s).")
        }
    }

    fun updateMediaTags(mediaId: String, tags: List<String>) {
        viewModelScope.launch {
            val cleaned = tags.map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.distinct()
            mediaDao.updateTags(mediaId, cleaned.joinToString(","))
        }
    }

    fun moveToTrash(ids: List<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            mediaDao.moveToTrash(ids, System.currentTimeMillis())
            clearSelection()
            showMessage("${ids.size} elemento(s) movidos a la Papelera.")
        }
    }

    fun restoreFromTrash(ids: List<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            mediaDao.restoreFromTrash(ids)
            showMessage("${ids.size} elemento(s) restaurados a tu galería.")
        }
    }

    fun deleteFromTrashPermanently(items: List<MediaItemEntity>, scope: TrashDeletionScope) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val count = container.transferEngine.deleteFromTrash(items, scope)
                if (scope == TrashDeletionScope.TELEGRAM_ONLY || scope == TrashDeletionScope.BOTH) {
                    runCatching { container.indexSyncManager.pushIndexToTelegram() }
                }
                showMessage("$count elemento(s) eliminados definitivamente.")
            }.onFailure {
                showMessage(HumanErrorMapper.map(it).message)
            }
        }
    }

    fun createVirtualAlbum(name: String, initialMediaIds: List<String> = emptyList()) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val albumId = UUID.randomUUID().toString()
            albumDao.upsertAlbum(VirtualAlbumEntity(albumId, trimmed, System.currentTimeMillis()))
            if (initialMediaIds.isNotEmpty()) {
                albumDao.addMediaToAlbum(initialMediaIds.map { AlbumMediaCrossRef(albumId, it) })
            }
            showMessage("Colección \"$trimmed\" creada.")
        }
    }

    fun addSelectedToVirtualAlbum(albumId: String) {
        val ids = _selectedIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            albumDao.addMediaToAlbum(ids.map { AlbumMediaCrossRef(albumId, it) })
            clearSelection()
            showMessage("${ids.size} elementos añadidos a la colección.")
        }
    }

    fun deleteVirtualAlbum(albumId: String) {
        viewModelScope.launch {
            albumDao.deleteLinksForAlbum(albumId)
            albumDao.deleteAlbum(albumId)
            if ((_activeAlbumScope.value as? ActiveAlbumScope.VirtualAlbum)?.albumId == albumId) {
                _activeAlbumScope.value = ActiveAlbumScope.None
            }
            showMessage("Colección eliminada. Tus fotos siguen intactas.")
        }
    }

    // --- Batch Planner & Full-Album Multi-Batch Sessions ---

    fun planBatch(criteria: BatchSelectionCriteria): PlannedBatch {
        return BatchPlanner.plan(allMedia.value, criteria)
    }

    fun buildAlbumBackupTarget(
        title: String,
        bucketName: String? = null,
        virtualAlbumId: String? = null
    ): AlbumBackupTarget {
        val explicitIds = virtualAlbumId?.let { id ->
            albumLinks.value.filter { it.albumId == id }.map { it.mediaId }.toSet()
        }
        val criteria = BatchSelectionCriteria(
            direction = BatchDirection.UPLOAD,
            bucketNames = bucketName?.let(::setOf) ?: emptySet(),
            explicitIds = explicitIds ?: emptySet(),
            maxFilesInBatch = Int.MAX_VALUE,
            maxTotalBatchBytes = Long.MAX_VALUE,
            sortOrder = BatchSortOrder.NEWEST_FIRST,
            wifiOnly = config.value.autoBackupWifiOnly
        )
        val batches = BatchPlanner.planAllBatches(allMedia.value, criteria)
        val pendingItems = batches.flatMap { it.selectedItems }
        return AlbumBackupTarget(
            title = title,
            bucketName = bucketName,
            virtualAlbumId = virtualAlbumId,
            pendingItems = pendingItems,
            totalPendingBytes = pendingItems.sumOf { it.sizeBytes },
            estimatedBatches = batches.size
        )
    }

    fun launchCustomBatch(
        title: String,
        criteria: BatchSelectionCriteria,
        chargingOnly: Boolean = false
    ) {
        if (!config.value.isConfigured) {
            showMessage("Primero vincula tu bot y canal de Telegram.")
            return
        }
        val planned = BatchPlanner.plan(allMedia.value, criteria)
        if (planned.selectedItems.isEmpty()) {
            showMessage("No hay elementos pendientes que cumplan estos filtros.")
            return
        }
        viewModelScope.launch {
            container.batchManager.startPlannedBatch(
                title = title,
                criteria = criteria,
                planned = planned,
                isAutoScheduled = false,
                chargingOnly = chargingOnly
            )
            clearSelection()
            showMessage("Lote iniciado con ${planned.selectedItems.size} elementos.")
        }
    }

    fun startFullAlbumBackupSession(
        title: String,
        bucketName: String? = null,
        virtualAlbumId: String? = null,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
        sortOrder: BatchSortOrder = BatchSortOrder.NEWEST_FIRST
    ) {
        if (!config.value.isConfigured) {
            showMessage("Primero vincula tu bot y canal de Telegram.")
            return
        }
        val explicitIds = virtualAlbumId?.let { id ->
            albumLinks.value.filter { it.albumId == id }.map { it.mediaId }.toSet()
        }
        val criteria = BatchSelectionCriteria(
            direction = BatchDirection.UPLOAD,
            bucketNames = bucketName?.let(::setOf) ?: emptySet(),
            explicitIds = explicitIds ?: emptySet(),
            maxFilesInBatch = Int.MAX_VALUE,
            maxTotalBatchBytes = Long.MAX_VALUE,
            sortOrder = sortOrder,
            wifiOnly = wifiOnly
        )
        viewModelScope.launch {
            val session = container.batchManager.startFullAlbumSession(
                title = title,
                allMedia = allMedia.value,
                criteria = criteria,
                chargingOnly = chargingOnly
            )
            if (session == null) {
                showMessage("Este álbum ya está completamente respaldado en Telegram.")
            } else {
                showMessage(
                    "Respaldo completo iniciado: ${session.totalItems} archivos en ${session.totalBatches} lote(s)."
                )
            }
        }
    }

    fun startSingleBatchAlbumBackup(
        title: String,
        bucketName: String? = null,
        virtualAlbumId: String? = null,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
        maxFiles: Int = BatchPlanner.DEFAULT_SUB_BATCH_MAX_FILES,
        maxBytes: Long = BatchPlanner.DEFAULT_SUB_BATCH_MAX_BYTES,
        sortOrder: BatchSortOrder = BatchSortOrder.NEWEST_FIRST
    ) {
        val explicitIds = virtualAlbumId?.let { id ->
            albumLinks.value.filter { it.albumId == id }.map { it.mediaId }.toSet()
        }
        val criteria = BatchSelectionCriteria(
            direction = BatchDirection.UPLOAD,
            bucketNames = bucketName?.let(::setOf) ?: emptySet(),
            explicitIds = explicitIds ?: emptySet(),
            maxFilesInBatch = maxFiles,
            maxTotalBatchBytes = maxBytes,
            sortOrder = sortOrder,
            wifiOnly = wifiOnly
        )
        launchCustomBatch(title, criteria, chargingOnly = chargingOnly)
    }

    fun enqueueSelectedUploadBatch() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        val criteria = BatchSelectionCriteria(
            direction = BatchDirection.UPLOAD,
            explicitIds = ids,
            maxFilesInBatch = Int.MAX_VALUE,
            maxTotalBatchBytes = Long.MAX_VALUE,
            sortOrder = BatchSortOrder.NEWEST_FIRST,
            wifiOnly = config.value.autoBackupWifiOnly
        )
        viewModelScope.launch {
            val session = container.batchManager.startFullAlbumSession(
                title = "Selección manual (${ids.size})",
                allMedia = allMedia.value,
                criteria = criteria
            )
            clearSelection()
            if (session == null) {
                showMessage("Los archivos seleccionados ya están respaldados o en cola.")
            } else {
                showMessage("Subida en cola: ${session.totalItems} archivo(s).")
            }
        }
    }

    fun enqueueSelectedDownloadBatch() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        val criteria = BatchSelectionCriteria(
            direction = BatchDirection.DOWNLOAD,
            explicitIds = ids,
            maxFilesInBatch = Int.MAX_VALUE,
            maxTotalBatchBytes = Long.MAX_VALUE,
            sortOrder = BatchSortOrder.NEWEST_FIRST,
            wifiOnly = false
        )
        viewModelScope.launch {
            val session = container.batchManager.startFullAlbumSession(
                title = "Descarga manual (${ids.size})",
                allMedia = allMedia.value,
                criteria = criteria
            )
            clearSelection()
            if (session == null) {
                showMessage("No hay archivos en la nube pendientes de descargar.")
            } else {
                showMessage("Descarga en cola: ${session.totalItems} archivo(s).")
            }
        }
    }

    fun pauseBatch(jobId: String) {
        viewModelScope.launch { container.batchManager.pauseBatch(jobId) }
    }

    fun resumeBatch(jobId: String) {
        viewModelScope.launch { container.batchManager.resumeBatch(jobId) }
    }

    fun cancelBatch(jobId: String) {
        viewModelScope.launch { container.batchManager.cancelBatch(jobId) }
    }

    fun pauseSession(sessionId: String) {
        viewModelScope.launch { container.batchManager.pauseSession(sessionId) }
    }

    fun resumeSession(sessionId: String) {
        viewModelScope.launch { container.batchManager.resumeSession(sessionId) }
    }

    fun cancelSession(sessionId: String) {
        viewModelScope.launch { container.batchManager.cancelSession(sessionId) }
    }

    fun retryFailedInSession(sessionId: String) {
        viewModelScope.launch { container.batchManager.retryFailedInSession(sessionId) }
    }

    // --- Single Item Viewer & Album Mesa Operations ---

    suspend fun resolvePlayableMediaUri(item: MediaItemEntity): Uri? = withContext(Dispatchers.IO) {
        if (!item.localUri.isNullOrBlank()) return@withContext Uri.parse(item.localUri)
        val cached = item.cachedCloudPath
        if (!cached.isNullOrBlank()) {
            val file = File(cached)
            if (file.exists() && file.length() > 0L) {
                container.previewStorage.touch(file)
                return@withContext Uri.fromFile(file)
            }
        }
        null
    }

    fun ensureCloudThumbnail(item: MediaItemEntity) {
        if (item.hasLocalCopy || !item.localThumbPath.isNullOrBlank() || item.telegramThumbFileId.isNullOrBlank()) return
        viewModelScope.launch {
            container.transferEngine.ensureCloudThumbnail(item)
        }
    }

    fun uploadSingleItem(item: MediaItemEntity) {
        if (!config.value.isConfigured) {
            showMessage("Vincula tu bot de Telegram antes de respaldar.")
            return
        }
        if (_viewerTransferByMediaId.value[item.id]?.isLoading == true) return
        viewModelScope.launch {
            setViewerTransfer(item.id, ViewerTransferState(isLoading = true, statusText = "Subiendo a Telegram…"))
            runCatching {
                container.transferEngine.uploadMediaItem(
                    item = item,
                    onProgress = { p ->
                        updateViewerTransfer(item.id) { it.copy(progress = p) }
                    },
                    onStatusMessage = { msg ->
                        updateViewerTransfer(item.id) { it.copy(statusText = msg) }
                    }
                )
                runCatching { container.indexSyncManager.pushIndexToTelegram() }
            }.onSuccess {
                clearViewerTransfer(item.id)
                showMessage("Respaldado en Telegram correctamente.")
            }.onFailure {
                val err = HumanErrorMapper.map(it)
                setViewerTransfer(item.id, ViewerTransferState(error = err))
                showMessage("${err.title}: ${err.message}")
            }
        }
    }

    fun downloadCloudItem(item: MediaItemEntity, saveToGallery: Boolean, onReady: (File) -> Unit = {}) {
        if (_viewerTransferByMediaId.value[item.id]?.isLoading == true) return
        viewModelScope.launch {
            setViewerTransfer(item.id, ViewerTransferState(isLoading = true, statusText = "Descargando desde Telegram…"))
            runCatching {
                container.transferEngine.downloadMediaItem(
                    item = item,
                    saveToDeviceGallery = saveToGallery,
                    onProgress = { p ->
                        updateViewerTransfer(item.id) { it.copy(progress = p) }
                    },
                    onStatusMessage = { msg ->
                        updateViewerTransfer(item.id) { it.copy(statusText = msg) }
                    }
                )
            }.onSuccess { file ->
                clearViewerTransfer(item.id)
                if (saveToGallery) showMessage("Guardado en la galería del teléfono.")
                onReady(file)
            }.onFailure {
                val err = HumanErrorMapper.map(it)
                setViewerTransfer(item.id, ViewerTransferState(error = err))
                showMessage("${err.title}: ${err.message}")
            }
        }
    }

    private fun setViewerTransfer(mediaId: String, state: ViewerTransferState) {
        _viewerTransferByMediaId.value = _viewerTransferByMediaId.value + (mediaId to state)
    }

    private fun updateViewerTransfer(mediaId: String, transform: (ViewerTransferState) -> ViewerTransferState) {
        val current = _viewerTransferByMediaId.value[mediaId] ?: ViewerTransferState()
        _viewerTransferByMediaId.value = _viewerTransferByMediaId.value + (mediaId to transform(current))
    }

    private fun clearViewerTransfer(mediaId: String) {
        _viewerTransferByMediaId.value = _viewerTransferByMediaId.value - mediaId
    }

    // --- Free Up Space (API 26–35) ---

    fun getFreeableItemsForAlbum(bucketName: String? = null, virtualAlbumId: String? = null): List<MediaItemEntity> {
        val freeable = freeableMedia.value
        return when {
            bucketName != null -> freeable.filter { it.bucketName == bucketName }
            virtualAlbumId != null -> {
                val allowed = albumLinks.value.filter { it.albumId == virtualAlbumId }.map { it.mediaId }.toSet()
                freeable.filter { it.id in allowed }
            }
            else -> freeable
        }
    }

    fun stagePendingFreeSpaceItems(items: List<MediaItemEntity>) {
        _pendingFreeSpaceItems.value = items
    }

    fun consumePendingFreeSpaceItems(): List<MediaItemEntity> {
        val items = _pendingFreeSpaceItems.value
        _pendingFreeSpaceItems.value = emptyList()
        return items
    }

    fun createFreeSpaceDeleteIntents(items: List<MediaItemEntity>): List<Pair<PendingIntent, List<MediaItemEntity>>> {
        return container.scanner.createNativeDeleteIntents(items)
    }

    fun onNativeFreeSpaceConfirmed(items: List<MediaItemEntity>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            mediaDao.markLocalFreedBatch(items.map { it.id })
            showMessage("Se liberaron ${items.size} copias locales. Siguen visibles y seguras en Telegram.")
        }
    }

    fun freeSpaceLegacy(
        items: List<MediaItemEntity>,
        onConsentRequired: (android.content.IntentSender, MediaItemEntity) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            when (val result = container.scanner.deleteLocalSingleOrLegacy(items)) {
                is LegacyDeleteResult.Deleted -> {
                    if (result.deletedIds.isNotEmpty()) {
                        mediaDao.markLocalFreedBatch(result.deletedIds)
                        showMessage("Se liberaron ${result.deletedIds.size} copias locales.")
                    } else {
                        showMessage("No se pudieron borrar archivos locales en este dispositivo.")
                    }
                }
                is LegacyDeleteResult.RequiresUserConsent -> {
                    if (result.deletedIds.isNotEmpty()) {
                        mediaDao.markLocalFreedBatch(result.deletedIds)
                    }
                    stagePendingFreeSpaceItems(listOf(result.pendingItem))
                    onConsentRequired(result.intentSender, result.pendingItem)
                }
            }
        }
    }

    // --- Settings, Themes, Grid, Album View Mode, Previews, Auto-Backup ---

    fun setThemePreset(preset: CistaThemePreset) {
        container.configStore.update { it.copy(themePreset = preset) }
    }

    fun setAppearanceMode(mode: AppearanceMode) {
        container.configStore.update { it.copy(appearanceMode = mode) }
    }

    fun setGridColumns(columns: Int) {
        val clamped = columns.coerceIn(TelegramConfig.MIN_GRID_COLUMNS, TelegramConfig.MAX_GRID_COLUMNS)
        if (config.value.gridColumns != clamped) {
            container.configStore.update { it.copy(gridColumns = clamped) }
        }
    }

    fun setAlbumDefaultViewMode(mode: AlbumViewMode) {
        container.configStore.update { it.copy(albumDefaultViewMode = mode) }
    }

    fun setHdCloudPreviewsEnabled(enabled: Boolean) {
        container.configStore.update { it.copy(hdCloudPreviewsEnabled = enabled) }
    }

    fun setHdPreviewBudgetMb(budgetMb: Int) {
        container.configStore.update {
            it.copy(
                hdPreviewBudgetMb = budgetMb.coerceIn(
                    TelegramConfig.MIN_HD_PREVIEW_BUDGET_MB,
                    TelegramConfig.MAX_HD_PREVIEW_BUDGET_MB
                )
            )
        }
    }

    fun setMesaBackdropTextureEnabled(enabled: Boolean) {
        container.configStore.update { it.copy(mesaBackdropTextureEnabled = enabled) }
    }

    fun updateAutoBackupSettings(transform: (TelegramConfig) -> TelegramConfig) {
        container.configStore.update(transform)
        container.batchManager.configureAutoBackup(container.configStore.config.value)
    }

    fun toggleAutoBackupFolder(folder: String) {
        updateAutoBackupSettings { cfg ->
            val current = cfg.autoBackupFolders
            val next = if (folder in current) current - folder else current + folder
            cfg.copy(autoBackupFoldersCsv = next.joinToString(","))
        }
    }

    fun clearAutoBackupFolders() {
        updateAutoBackupSettings { it.copy(autoBackupFoldersCsv = "") }
    }

    fun syncIndexNow() {
        viewModelScope.launch {
            runCatching { container.indexSyncManager.pushIndexToTelegram() }
                .onSuccess { showMessage("Índice de respaldo actualizado y fijado en Telegram.") }
                .onFailure { showMessage(HumanErrorMapper.map(it).message) }
        }
    }

    fun restoreIndexNow() {
        viewModelScope.launch {
            runCatching { container.indexSyncManager.restoreIndexFromTelegram() }
                .onSuccess { summary ->
                    showMessage(
                        "Catálogo restaurado: ${summary.restoredItems} en nube, " +
                            "${summary.matchedLocalItems} enlazados con tu teléfono."
                    )
                }
                .onFailure { showMessage(HumanErrorMapper.map(it).message) }
        }
    }

    fun setIncludeGps(enabled: Boolean) {
        container.configStore.update { it.copy(includeGpsInCaption = enabled) }
    }

    fun setBiometricLock(enabled: Boolean) {
        container.configStore.update { it.copy(biometricLockEnabled = enabled) }
    }

    fun clearPreviewCache() {
        viewModelScope.launch {
            val freed = container.transferEngine.clearPreviewCache()
            showMessage("Caché temporal liberada (${Formatters.formatBytes(freed)}).")
        }
    }

    fun clearHdPreviews() {
        viewModelScope.launch {
            val freed = container.transferEngine.clearHdPreviews()
            showMessage("Vistas previas HD liberadas (${Formatters.formatBytes(freed)}).")
        }
    }

    fun previewCacheSizeBytes(): Long = container.transferEngine.previewCacheSizeBytes()

    fun hdPreviewsSizeBytes(): Long = container.transferEngine.hdPreviewsSizeBytes()

    // --- Onboarding Wizard ---

    fun resetOnboardingWithCurrentConfig() {
        val cfg = config.value
        _onboarding.value = OnboardingUiState(
            step = 1,
            tokenInput = cfg.botToken,
            validatedBotUsername = cfg.botUsername.takeIf { it.isNotBlank() },
            selectedChatId = cfg.chatId,
            selectedChatTitle = cfg.chatTitle,
            selectedChatType = cfg.chatType,
            selectedChatIsForum = cfg.isForum,
            selectedTopicId = cfg.selectedTopicId,
            selectedTopicName = cfg.selectedTopicName
        )
    }

    fun updateOnboardingToken(value: String) {
        _onboarding.value = _onboarding.value.copy(tokenInput = value, error = null)
    }

    fun validateBotToken() {
        val token = _onboarding.value.tokenInput.trim()
        if (token.isEmpty()) {
            _onboarding.value = _onboarding.value.copy(
                error = HumanError(
                    "Falta el token",
                    "Pega el token que te entregó @BotFather.",
                    "Tiene un formato como 123456789:ABCdef..."
                )
            )
            return
        }
        viewModelScope.launch {
            _onboarding.value = _onboarding.value.copy(isValidatingToken = true, error = null)
            runCatching { container.telegramApi.getMe(token) }
                .onSuccess { me ->
                    val username = me.username ?: me.firstName
                    _onboarding.value = _onboarding.value.copy(
                        isValidatingToken = false,
                        validatedBotUsername = username,
                        step = 2
                    )
                }
                .onFailure {
                    _onboarding.value = _onboarding.value.copy(
                        isValidatingToken = false,
                        error = HumanErrorMapper.map(it)
                    )
                }
        }
    }

    fun detectChatsAutomatically() {
        val token = _onboarding.value.tokenInput.trim()
        viewModelScope.launch {
            _onboarding.value = _onboarding.value.copy(isDetectingChats = true, error = null)
            runCatching { container.telegramApi.detectCandidateChats(token) }
                .onSuccess { chats ->
                    _onboarding.value = _onboarding.value.copy(
                        isDetectingChats = false,
                        detectedChats = chats,
                        error = if (chats.isEmpty()) {
                            HumanError(
                                "Aún no vemos ningún canal o grupo",
                                "Tu bot todavía no recibió ningún mensaje reciente.",
                                "Añade @${_onboarding.value.validatedBotUsername ?: "tu_bot"} como administrador en tu canal o grupo privado, escribe \"hola\" ahí y vuelve a pulsar Detectar."
                            )
                        } else null
                    )
                }
                .onFailure {
                    _onboarding.value = _onboarding.value.copy(
                        isDetectingChats = false,
                        error = HumanErrorMapper.map(it)
                    )
                }
        }
    }

    fun selectDetectedChat(chat: DetectedChat, topicId: Int? = null, topicName: String? = null) {
        _onboarding.value = _onboarding.value.copy(
            selectedChatId = chat.chatId.toString(),
            selectedChatTitle = chat.title,
            selectedChatType = chat.type,
            selectedChatIsForum = chat.isForum,
            selectedTopicId = topicId,
            selectedTopicName = topicName,
            step = 3,
            error = null
        )
    }

    fun setManualChatId(chatId: String, topicId: Int? = null) {
        _onboarding.value = _onboarding.value.copy(
            selectedChatId = chatId.trim(),
            selectedTopicId = topicId,
            error = null
        )
    }

    fun goToOnboardingStep(step: Int) {
        _onboarding.value = _onboarding.value.copy(step = step, error = null)
    }

    fun testAndSaveConnection(onSuccess: () -> Unit) {
        val state = _onboarding.value
        val token = state.tokenInput.trim()
        val chatId = state.selectedChatId.trim()
        if (token.isEmpty() || chatId.isEmpty()) {
            _onboarding.value = state.copy(
                error = HumanError(
                    "Datos incompletos",
                    "Necesitamos tanto el token del bot como el canal o grupo de destino.",
                    "Regresa al paso anterior y detecta o escribe el identificador del canal."
                )
            )
            return
        }

        viewModelScope.launch {
            _onboarding.value = state.copy(isTestingConnection = true, error = null)
            runCatching {
                container.telegramApi.verifyConnection(token, chatId, state.selectedTopicId)
            }.onSuccess { result ->
                container.configStore.update {
                    it.copy(
                        botToken = token,
                        botUsername = result.botUsername,
                        chatId = chatId,
                        chatTitle = result.chatTitle,
                        chatType = result.chatType,
                        isForum = result.isForum,
                        selectedTopicId = state.selectedTopicId,
                        selectedTopicName = state.selectedTopicName,
                        pinnedIndexMessageId = result.existingPinnedIndexMessageId
                    )
                }
                _onboarding.value = _onboarding.value.copy(
                    isTestingConnection = false,
                    connectionResult = result
                )
                if (result.existingPinnedIndexFileId == null) {
                    onSuccess()
                }
            }.onFailure {
                _onboarding.value = _onboarding.value.copy(
                    isTestingConnection = false,
                    error = HumanErrorMapper.map(it)
                )
            }
        }
    }

    fun restoreDetectedBackupInOnboarding(onFinished: () -> Unit) {
        val fileId = _onboarding.value.connectionResult?.existingPinnedIndexFileId ?: return
        viewModelScope.launch {
            _onboarding.value = _onboarding.value.copy(isRestoringIndex = true, error = null)
            runCatching { container.indexSyncManager.restoreIndexFromTelegram(fileId) }
                .onSuccess { summary ->
                    _onboarding.value = _onboarding.value.copy(
                        isRestoringIndex = false,
                        restoreSummary = summary
                    )
                    showMessage("Respaldo restaurado (${summary.restoredItems + summary.matchedLocalItems} elementos).")
                    onFinished()
                }
                .onFailure {
                    _onboarding.value = _onboarding.value.copy(
                        isRestoringIndex = false,
                        error = HumanErrorMapper.map(it)
                    )
                }
        }
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun consumeMessage() {
        _snackbarMessage.value = null
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return CistaViewModel(container) as T
                }
            }
    }
}
