package com.cista.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.collectAsState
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cista.app.core.BiometricLockHelper
import com.cista.app.core.CistaApp
import com.cista.app.data.local.MediaItemEntity
import com.cista.app.ui.CistaViewModel
import com.cista.app.ui.albums.AlbumsScreen
import com.cista.app.ui.batches.BatchesScreen
import com.cista.app.ui.gallery.GalleryScreen
import com.cista.app.ui.onboarding.OnboardingScreen
import com.cista.app.ui.settings.SettingsScreen
import com.cista.app.ui.theme.CistaTheme
import com.cista.app.ui.viewer.MediaViewerScreen

private enum class BottomTab(val label: String, val icon: ImageVector) {
    GALLERY("Galería", Icons.Default.PhotoLibrary),
    ALBUMS("Álbumes", Icons.Default.Collections),
    BATCHES("Lotes", Icons.Default.CloudUpload),
    SETTINGS("Ajustes", Icons.Default.Settings)
}

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as CistaApp).container

        setContent {
            CistaTheme {
                val vm: CistaViewModel = viewModel(factory = CistaViewModel.factory(container))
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
    val config by viewModel.config.collectAsState()
    val snackbarMsg by viewModel.snackbarMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var unlocked by remember { mutableStateOf(!config.biometricLockEnabled) }
    var currentTab by remember { mutableStateOf(BottomTab.GALLERY) }
    var showOnboarding by remember { mutableStateOf(!config.isConfigured) }
    var viewerMediaId by remember { mutableStateOf<String?>(null) }
    var pendingFreeSpaceItems by remember { mutableStateOf<List<MediaItemEntity>>(emptyList()) }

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

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && pendingFreeSpaceItems.isNotEmpty()) {
            viewModel.onNativeFreeSpaceConfirmed(pendingFreeSpaceItems)
        }
        pendingFreeSpaceItems = emptyList()
    }

    LaunchedEffect(hasMediaPermission) {
        if (hasMediaPermission) {
            viewModel.refreshDeviceGallery()
        }
    }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(config.biometricLockEnabled) {
        if (config.biometricLockEnabled && !unlocked && BiometricLockHelper.isAvailable(activity)) {
            BiometricLockHelper.authenticate(
                activity = activity,
                onSuccess = { unlocked = true },
                onError = {}
            )
        }
    }

    if (config.biometricLockEnabled && !unlocked) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(48.dp))
                Text("Cista. está bloqueada", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Button(
                    onClick = {
                        BiometricLockHelper.authenticate(
                            activity = activity,
                            onSuccess = { unlocked = true },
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
            onFinished = { showOnboarding = false }
        )
        return
    }

    if (viewerMediaId != null) {
        MediaViewerScreen(
            mediaId = viewerMediaId!!,
            viewModel = viewModel,
            onBack = { viewerMediaId = null }
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                BottomTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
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
                BottomTab.GALLERY -> GalleryScreen(
                    viewModel = viewModel,
                    hasMediaPermission = hasMediaPermission,
                    onRequestMediaPermission = { permissionLauncher.launch(requiredMediaPermissions) },
                    onOpenOnboarding = {
                        viewModel.resetOnboardingWithCurrentConfig()
                        showOnboarding = true
                    },
                    onOpenMedia = { mediaId -> viewerMediaId = mediaId }
                )

                BottomTab.ALBUMS -> AlbumsScreen(
                    viewModel = viewModel,
                    onNavigateToGallery = { currentTab = BottomTab.GALLERY }
                )

                BottomTab.BATCHES -> BatchesScreen(
                    viewModel = viewModel,
                    onOpenOnboarding = {
                        viewModel.resetOnboardingWithCurrentConfig()
                        showOnboarding = true
                    }
                )

                BottomTab.SETTINGS -> SettingsScreen(
                    viewModel = viewModel,
                    onOpenOnboarding = { showOnboarding = true },
                    onRequestFreeUpSpace = { items ->
                        val pendingIntent = viewModel.createFreeSpaceDeleteIntent(items)
                        if (pendingIntent != null) {
                            pendingFreeSpaceItems = items
                            deleteRequestLauncher.launch(
                                IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                            )
                        } else {
                            viewModel.freeSpaceLegacy(items)
                        }
                    }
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
