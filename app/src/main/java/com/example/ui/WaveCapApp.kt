package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.CaptureRuntimeState
import com.example.model.AudioSourceOption
import com.example.model.CaptureState
import com.example.model.RecordingItem
import com.example.service.AudioCaptureService
import com.example.ui.components.AudioTrimSheet
import com.example.ui.components.StudioTopBar
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.WaveCapTheme

private enum class WaveCapTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    STUDIO("Studio", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq),
    RECORDINGS("Recordings", Icons.Rounded.FolderCopy, Icons.Outlined.FolderCopy),
    SETTINGS("Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun WaveCapApp(
    viewModel: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val captureState by viewModel.captureState.collectAsStateWithLifecycle()
    val isOverlayRunning by viewModel.isOverlayRunning.collectAsStateWithLifecycle()
    val isProjectionArmed by viewModel.isProjectionArmed.collectAsStateWithLifecycle()
    val isProjectMediaAllowedBySystem by viewModel.isProjectMediaAllowedBySystem.collectAsStateWithLifecycle()
    val isGrantingRoot by viewModel.isGrantingRoot.collectAsStateWithLifecycle()
    val connectedExternalMics by viewModel.connectedExternalMics.collectAsStateWithLifecycle()
    val isSavingTrim by viewModel.isSavingTrim.collectAsStateWithLifecycle()
    val groupedRecordings by viewModel.groupedRecordings.collectAsStateWithLifecycle()
    val latestRecording by viewModel.latestRecording.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalCount.collectAsStateWithLifecycle()
    val totalSizeBytes by viewModel.totalSizeBytes.collectAsStateWithLifecycle()
    val selectedFormatFilter by viewModel.selectedFormatFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(WaveCapTab.STUDIO) }
    var trimTarget by remember { mutableStateOf<RecordingItem?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasOverlayPermission by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAudioPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                hasOverlayPermission = Settings.canDrawOverlays(context)
                viewModel.refreshPrivilegeStatus()
                viewModel.syncOverlayIfPermitted()
                viewModel.refreshRecordings()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            AudioCaptureService.startCapture(context, result.resultCode, data)
        }
    }

    val triggerSourceCapture: () -> Unit = {
        when {
            settings.audioSource == AudioSourceOption.EXTERNAL_MIC && connectedExternalMics.isEmpty() -> {
                CaptureRuntimeState.updateCaptureState(
                    CaptureState.Error("No external microphone detected. Connect a USB-C, 3.5mm wired, or Bluetooth mic.")
                )
            }
            !settings.audioSource.requiresMediaProjection -> {
                AudioCaptureService.startMicCapture(context)
            }
            isProjectionArmed -> {
                // Reuse armed standby MediaProjection without showing any screen-share prompt!
                AudioCaptureService.startArmedCapture(context)
            }
            else -> {
                val projectionManager = context.getSystemService(MediaProjectionManager::class.java)
                mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        triggerSourceCapture()
    }

    val startCaptureWithChecks: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            triggerSourceCapture()
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            startCaptureWithChecks()
        }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val allowed = Settings.canDrawOverlays(context)
        hasOverlayPermission = allowed
        if (allowed) {
            viewModel.setOverlayEnabled(true)
        }
    }

    val requestOverlayPermission: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        overlayPermissionLauncher.launch(intent)
    }

    val handleToggleOverlay: () -> Unit = {
        if (!hasOverlayPermission) {
            requestOverlayPermission()
        } else {
            val next = !(settings.overlayEnabled && isOverlayRunning)
            viewModel.setOverlayEnabled(next)
        }
    }

    val handleToggleCapture: () -> Unit = {
        when (captureState) {
            is CaptureState.Capturing -> viewModel.stopCapture()
            is CaptureState.Finalizing -> Unit
            is CaptureState.Idle, is CaptureState.Error -> {
                if (!hasAudioPermission) {
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    startCaptureWithChecks()
                }
            }
        }
    }

    if (currentTab != WaveCapTab.STUDIO) {
        BackHandler { currentTab = WaveCapTab.STUDIO }
    }

    WaveCapTheme(themeMode = settings.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val isExpandedWidth = maxWidth >= 840.dp
            val previewPath = remember(settings.organizeByDate) {
                viewModel.buildPreviewPath(settings.organizeByDate)
            }

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar {
                            WaveCapTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(modifier = Modifier.fillMaxHeight()) {
                            WaveCapTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        StudioTopBar(
                            themeMode = settings.themeMode,
                            isOverlayEnabled = settings.overlayEnabled,
                            isOverlayRunning = isOverlayRunning,
                            onCycleTheme = viewModel::cycleThemeMode,
                            onToggleOverlay = handleToggleOverlay
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            Crossfade(targetState = currentTab, label = "tabCrossfade") { tab ->
                                when (tab) {
                                    WaveCapTab.STUDIO -> StudioScreen(
                                        settings = settings,
                                        captureState = captureState,
                                        isProjectionArmed = isProjectionArmed,
                                        isProjectMediaAllowedBySystem = isProjectMediaAllowedBySystem,
                                        isGrantingRoot = isGrantingRoot,
                                        connectedExternalMics = connectedExternalMics,
                                        latestRecording = latestRecording,
                                        playbackState = playbackState,
                                        previewTargetPath = previewPath,
                                        hasAudioPermission = hasAudioPermission,
                                        hasOverlayPermission = hasOverlayPermission,
                                        isExpandedWidth = isExpandedWidth,
                                        onRequestAudioPermission = {
                                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        },
                                        onRequestOverlayPermission = requestOverlayPermission,
                                        onSelectAudioSource = viewModel::setAudioSource,
                                        onSelectExternalMic = viewModel::setPreferredExternalMic,
                                        onToggleKeepSessionAlive = viewModel::setKeepSessionAlive,
                                        onGrantRootAccess = viewModel::grantRootPermanentAccess,
                                        onSelectFormat = viewModel::setFormat,
                                        onToggleCapture = handleToggleCapture,
                                        onTogglePlayLatest = viewModel::togglePlay,
                                        onTrimLatest = { item ->
                                            viewModel.stopPlayback()
                                            trimTarget = item
                                        },
                                        onSeekPlayback = viewModel::seekPlayback,
                                        onOpenRecordings = { currentTab = WaveCapTab.RECORDINGS },
                                        onDismissError = viewModel::clearError
                                    )

                                    WaveCapTab.RECORDINGS -> LibraryScreen(
                                        groupedRecordings = groupedRecordings,
                                        totalCount = totalCount,
                                        totalSizeBytes = totalSizeBytes,
                                        organizeByDate = settings.organizeByDate,
                                        selectedFormatFilter = selectedFormatFilter,
                                        searchQuery = searchQuery,
                                        playbackState = playbackState,
                                        onSelectFormatFilter = viewModel::setFormatFilter,
                                        onSearchQueryChange = viewModel::setSearchQuery,
                                        onRefresh = viewModel::refreshRecordings,
                                        onTogglePlay = viewModel::togglePlay,
                                        onTrim = { item ->
                                            viewModel.stopPlayback()
                                            trimTarget = item
                                        },
                                        onSeekPlayback = viewModel::seekPlayback,
                                        onStopPlayback = viewModel::stopPlayback,
                                        onRename = viewModel::renameRecording,
                                        onDelete = viewModel::deleteRecording
                                    )

                                    WaveCapTab.SETTINGS -> SettingsScreen(
                                        settings = settings,
                                        previewTargetPath = previewPath,
                                        hasOverlayPermission = hasOverlayPermission,
                                        isOverlayRunning = isOverlayRunning,
                                        isProjectionArmed = isProjectionArmed,
                                        isProjectMediaAllowedBySystem = isProjectMediaAllowedBySystem,
                                        isGrantingRoot = isGrantingRoot,
                                        onSelectTheme = viewModel::setThemeMode,
                                        onSelectFormat = viewModel::setFormat,
                                        onSelectBitrate = viewModel::setBitrate,
                                        onSelectSampleRate = viewModel::setSampleRate,
                                        onToggleOrganizeByDate = viewModel::setOrganizeByDate,
                                        onToggleKeepSessionAlive = viewModel::setKeepSessionAlive,
                                        onGrantRootAccess = viewModel::grantRootPermanentAccess,
                                        onReleaseArmedSession = viewModel::releaseArmedSession,
                                        onToggleOverlay = { enabled ->
                                            if (enabled && !hasOverlayPermission) {
                                                requestOverlayPermission()
                                            } else {
                                                viewModel.setOverlayEnabled(enabled)
                                            }
                                        },
                                        onRequestOverlayPermission = requestOverlayPermission
                                    )
                                }
                            }
                        }
                    }
                }
            }

            trimTarget?.let { target ->
                AudioTrimSheet(
                    item = target,
                    isSavingTrim = isSavingTrim,
                    onDismiss = { if (!isSavingTrim) trimTarget = null },
                    onSaveTrim = { startMs, endMs, overwriteOriginal ->
                        viewModel.trimRecording(
                            item = target,
                            startMs = startMs,
                            endMs = endMs,
                            overwriteOriginal = overwriteOriginal,
                            onComplete = { trimTarget = null }
                        )
                    }
                )
            }
        }
    }
}
