package com.cista.app

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cista.app.core.BiometricLockHelper
import com.cista.app.core.CistaApp
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.ui.ActiveAlbumScope
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.MainNavTab
import com.cista.app.ui.albums.AlbumDetailScreen
import com.cista.app.ui.albums.AlbumsScreen
import com.cista.app.ui.batches.BatchesScreen
import com.cista.app.ui.components.CistaDragonflyMark
import com.cista.app.ui.gallery.GalleryScreen
import com.cista.app.ui.onboarding.OnboardingScreen
import com.cista.app.ui.settings.SettingsScreen
import com.cista.app.ui.theme.CistaTheme
import com.cista.app.ui.viewer.MediaViewerScreen

private data class BottomTabMeta(
    val tab: MainNavTab,
    val label: String,
    val icon: ImageVector
)

private val bottomTabs = listOf(
    BottomTabMeta(MainNavTab.GALLERY, "Galería", Icons.Rounded.PhotoLibrary),
    BottomTabMeta(MainNavTab.ALBUMS, "Álbumes", Icons.Rounded.Collections),
    BottomTabMeta(MainNavTab.BATCHES, "Lotes", Icons.Rounded.CloudUpload),
    BottomTabMeta(MainNavTab.SETTINGS, "Ajustes", Icons.Rounded.Settings)
)

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as CistaApp).container

        setContent {
            val vm: CistaViewModel = viewModel(factory = CistaViewModel.factory(container))
            val config by vm.config.collectAsStateWithLifecycle()
            CistaTheme(
                preset = config.themePreset,
                appearanceMode = config.appearanceMode
            ) {
                CistaRootHost(activity = this, viewModel = vm)
            }
        }
    }
}

@Composable
private fun CistaRootHost(
    activity: FragmentActivity,
    viewModel: CistaViewModel
) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val showOnboarding by viewModel.showOnboarding.collectAsStateWithLifecycle()
    val viewerMediaId by viewModel.viewerMediaId.collectAsStateWithLifecycle()
    val unlocked by viewModel.isUnlocked.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val showSearchBar by viewModel.showSearchBar.collectAsStateWithLifecycle()
    val activeAlbumScope by viewModel.activeAlbumScope.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var remainingNativeDeleteBatches by remember {
        mutableStateOf<List<Pair<PendingIntent, List<MediaItemEntity>>>>(emptyList())
    }
    var remainingLegacyItems by remember { mutableStateOf<List<MediaItemEntity>>(emptyList()) }

    val requiredMediaPermissions = remember { buildRequiredPermissions() }
    var hasMediaPermission by remember {
        mutableStateOf(checkHasMediaPermission(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasMediaPermission = checkHasMediaPermission(context)
        if (hasMediaPermission) {
            viewModel.refreshDeviceGallery()
        }
    }

    lateinit var launchLegacyFlow: (List<MediaItemEntity>) -> Unit

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val confirmedChunk = viewModel.consumePendingFreeSpaceItems()
        if (result.resultCode == Activity.RESULT_OK && confirmedChunk.isNotEmpty()) {
            viewModel.onNativeFreeSpaceConfirmed(confirmedChunk)
        }
        // Advance to next chunk for API 30+ >250 items
        val nextNative = remainingNativeDeleteBatches.firstOrNull()
        if (nextNative != null && result.resultCode == Activity.RESULT_OK) {
            viewModel.stagePendingFreeSpaceItems(nextNative.second)
        } else {
            remainingNativeDeleteBatches = emptyList()
        }

        // Advance API 29 RecoverableSecurityException sequential queue
        if (remainingLegacyItems.isNotEmpty() && result.resultCode == Activity.RESULT_OK) {
            val rest = remainingLegacyItems
            remainingLegacyItems = emptyList()
            launchLegacyFlow(rest)
        } else if (result.resultCode != Activity.RESULT_OK) {
            remainingLegacyItems = emptyList()
        }
    }

    launchLegacyFlow = { items ->
        if (items.isNotEmpty()) {
            viewModel.freeSpaceLegacy(items) { intentSender, pendingItem ->
                val idx = items.indexOfFirst { it.id == pendingItem.id }
                remainingLegacyItems = if (idx >= 0 && idx + 1 < items.size) {
                    items.subList(idx + 1, items.size)
                } else {
                    emptyList()
                }
                deleteRequestLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
        }
    }

    val pendingDeleteItems by viewModel.pendingFreeSpaceItems.collectAsStateWithLifecycle()
    LaunchedEffect(pendingDeleteItems, remainingNativeDeleteBatches) {
        val next = remainingNativeDeleteBatches.firstOrNull() ?: return@LaunchedEffect
        if (pendingDeleteItems.isNotEmpty() && next.second == pendingDeleteItems) {
            remainingNativeDeleteBatches = remainingNativeDeleteBatches.drop(1)
            deleteRequestLauncher.launch(IntentSenderRequest.Builder(next.first.intentSender).build())
        }
    }

    val requestFreeUpSpace: (List<MediaItemEntity>) -> Unit = { items ->
        if (items.isNotEmpty()) {
            val intents = viewModel.createFreeSpaceDeleteIntents(items)
            if (intents.isNotEmpty()) {
                val first = intents.first()
                viewModel.stagePendingFreeSpaceItems(first.second)
                remainingNativeDeleteBatches = intents
            } else {
                launchLegacyFlow(items)
            }
        }
    }

    LaunchedEffect(hasMediaPermission) {
        if (hasMediaPermission) {
            viewModel.scanDeviceGalleryIfNeeded()
        }
    }

    LaunchedEffect(snackbarMsg, viewerMediaId) {
        if (viewerMediaId == null) {
            snackbarMsg?.let { msg ->
                snackbarHostState.showSnackbar(msg)
                viewModel.consumeMessage()
            }
        }
    }

    LaunchedEffect(config.biometricLockEnabled) {
        if (config.biometricLockEnabled && !unlocked && BiometricLockHelper.isAvailable(activity)) {
            BiometricLockHelper.authenticate(
                activity = activity,
                onSuccess = { viewModel.markUnlocked() },
                onError = {}
            )
        }
    }

    // Hierarchical BackHandler so back gestures NEVER unexpectedly close the app or lose scroll position
    BackHandler(
        enabled = viewerMediaId != null ||
            showOnboarding ||
            selectedIds.isNotEmpty() ||
            showSearchBar ||
            activeAlbumScope != ActiveAlbumScope.None ||
            currentTab != MainNavTab.GALLERY
    ) {
        when {
            viewerMediaId != null -> viewModel.closeViewer()
            showOnboarding -> viewModel.closeOnboarding()
            selectedIds.isNotEmpty() -> viewModel.clearSelection()
            showSearchBar -> viewModel.setShowSearchBar(false)
            activeAlbumScope != ActiveAlbumScope.None -> viewModel.closeAlbumDetail()
            currentTab != MainNavTab.GALLERY -> viewModel.selectTab(MainNavTab.GALLERY)
        }
    }

    if (config.biometricLockEnabled && !unlocked) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CistaDragonflyMark(
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp)
                )
                Text(
                    "Cista. está bloqueada",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        BiometricLockHelper.authenticate(
                            activity = activity,
                            onSuccess = { viewModel.markUnlocked() },
                            onError = { viewModel.showMessage(it) }
                        )
                    }
                ) {
                    Text("Desbloquear con huella o PIN")
                }
            }
        }
        return
    }

    if (showOnboarding) {
        OnboardingScreen(
            viewModel = viewModel,
            allowSkip = true,
            onFinished = { viewModel.closeOnboarding() }
        )
        return
    }

    // Single root Box keeps Gallery / AlbumDetail mounted beneath overlay MediaViewerScreen
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (activeAlbumScope == ActiveAlbumScope.None) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 0.dp
                    ) {
                        bottomTabs.forEach { tabMeta ->
                            NavigationBarItem(
                                selected = currentTab == tabMeta.tab,
                                onClick = {
                                    viewModel.selectTab(tabMeta.tab)
                                },
                                icon = { Icon(tabMeta.icon, contentDescription = tabMeta.label) },
                                label = { Text(tabMeta.label) }
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = padding.calculateBottomPadding())
            ) {
                when (currentTab) {
                    MainNavTab.GALLERY -> GalleryScreen(
                        viewModel = viewModel,
                        hasMediaPermission = hasMediaPermission,
                        onRequestMediaPermission = { permissionLauncher.launch(requiredMediaPermissions) },
                        onOpenOnboarding = { viewModel.openOnboarding() },
                        onOpenMedia = { mediaId -> viewModel.openViewer(mediaId, fromAlbumScope = false) },
                        onRequestFreeUpSpace = requestFreeUpSpace
                    )

                    MainNavTab.ALBUMS -> {
                        val scope = activeAlbumScope
                        if (scope != ActiveAlbumScope.None) {
                            AlbumDetailScreen(
                                scope = scope,
                                viewModel = viewModel,
                                onBack = { viewModel.closeAlbumDetail() },
                                onOpenViewer = { mediaId -> viewModel.openViewer(mediaId, fromAlbumScope = true) }
                            )
                        } else {
                            AlbumsScreen(
                                viewModel = viewModel,
                                onRequestFreeSpace = requestFreeUpSpace
                            )
                        }
                    }

                    MainNavTab.BATCHES -> BatchesScreen(
                        viewModel = viewModel,
                        onOpenOnboarding = { viewModel.openOnboarding() }
                    )

                    MainNavTab.SETTINGS -> SettingsScreen(
                        viewModel = viewModel,
                        onOpenOnboarding = { viewModel.openOnboarding() },
                        onRequestFreeUpSpace = requestFreeUpSpace
                    )
                }
            }
        }

        // Overlay MediaViewerScreen so underlying Gallery / AlbumDetail stays mounted
        AnimatedVisibility(
            visible = viewerMediaId != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            viewerMediaId?.let { id ->
                MediaViewerScreen(
                    initialMediaId = id,
                    viewModel = viewModel,
                    onBack = { viewModel.closeViewer() },
                    onRequestFreeUpSpace = requestFreeUpSpace
                )
            }
        }
    }
}

private fun buildRequiredPermissions(): Array<String> {
    return buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
            add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(Manifest.permission.ACCESS_MEDIA_LOCATION)
        }
    }.toTypedArray()
}

private fun checkHasMediaPermission(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val img = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        val vid = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        img || vid
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}
