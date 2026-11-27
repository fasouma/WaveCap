package com.example.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AudioFormatOption
import com.example.model.AudioSourceOption
import com.example.model.CaptureState
import com.example.model.ExternalMicDevice
import com.example.model.PlaybackState
import com.example.model.RecorderSettings
import com.example.model.RecordingItem
import com.example.ui.components.AcousticSpectrumCanvas
import com.example.ui.components.PulseRecordButton
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioColors
import com.example.util.Formatters
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun StudioScreen(
    settings: RecorderSettings,
    captureStateFlow: StateFlow<CaptureState>,
    isProjectionArmed: Boolean,
    isProjectMediaAllowedBySystem: Boolean,
    isGrantingRoot: Boolean,
    connectedExternalMics: List<ExternalMicDevice>,
    latestRecording: RecordingItem?,
    playbackStateFlow: StateFlow<PlaybackState>,
    previewTargetPath: String,
    hasAudioPermission: Boolean,
    hasOverlayPermission: Boolean,
    isExpandedWidth: Boolean,
    onRequestAudioPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onSelectAudioSource: (AudioSourceOption) -> Unit,
    onSelectExternalMic: (Int?) -> Unit,
    onToggleKeepSessionAlive: (Boolean) -> Unit,
    onGrantRootAccess: () -> Unit,
    onSelectFormat: (AudioFormatOption) -> Unit,
    onToggleCapture: () -> Unit,
    onTogglePlayLatest: (RecordingItem) -> Unit,
    onTrimLatest: (RecordingItem) -> Unit,
    onSeekPlayback: (Long) -> Unit,
    onOpenRecordings: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCapturing by remember(captureStateFlow) {
        captureStateFlow.map { it is CaptureState.Capturing }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = captureStateFlow.value is CaptureState.Capturing)

    val sourceLocked by remember(captureStateFlow) {
        captureStateFlow.map { it is CaptureState.Capturing || it is CaptureState.Finalizing }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = captureStateFlow.value is CaptureState.Capturing ||
            captureStateFlow.value is CaptureState.Finalizing
    )

    val errorState by remember(captureStateFlow) {
        captureStateFlow.map { it as? CaptureState.Error }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = captureStateFlow.value as? CaptureState.Error)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = if (isExpandedWidth) 960.dp else 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AudioSourceSelectorBanner(
                selectedSource = settings.audioSource,
                preferredExternalMicId = settings.preferredExternalMicId,
                connectedExternalMics = connectedExternalMics,
                keepSessionAlive = settings.keepSessionAlive,
                isProjectionArmed = isProjectionArmed,
                isProjectMediaAllowedBySystem = isProjectMediaAllowedBySystem,
                isGrantingRoot = isGrantingRoot,
                sourceSelectionEnabled = !sourceLocked,
                hasAudioPermission = hasAudioPermission,
                hasOverlayPermission = hasOverlayPermission,
                onSelectAudioSource = onSelectAudioSource,
                onSelectExternalMic = onSelectExternalMic,
                onToggleKeepSessionAlive = onToggleKeepSessionAlive,
                onGrantRootAccess = onGrantRootAccess,
                onRequestAudioPermission = onRequestAudioPermission,
                onRequestOverlayPermission = onRequestOverlayPermission
            )

            AnimatedVisibility(
                visible = errorState != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                ErrorCalloutCard(
                    message = errorState?.message.orEmpty(),
                    onDismiss = onDismissError
                )
            }

            if (isExpandedWidth) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1.15f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        VisualizerStageCard(
                            captureStateFlow = captureStateFlow,
                            settings = settings,
                            isProjectionArmed = isProjectionArmed,
                            isProjectMediaAllowedBySystem = isProjectMediaAllowedBySystem,
                            previewTargetPath = previewTargetPath,
                            onToggleCapture = onToggleCapture
                        )
                    }
                    Column(
                        modifier = Modifier.weight(0.85f),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AnimatedVisibility(visible = latestRecording != null && !isCapturing) {
                            latestRecording?.let { item ->
                                LatestRecordingQuickPlayer(
                                    item = item,
                                    playbackStateFlow = playbackStateFlow,
                                    onTogglePlay = { onTogglePlayLatest(item) },
                                    onTrim = { onTrimLatest(item) },
                                    onSeek = onSeekPlayback,
                                    onOpenLibrary = onOpenRecordings
                                )
                            }
                        }

                        FormatSelectorSection(
                            settings = settings,
                            enabled = !sourceLocked,
                            onSelectFormat = onSelectFormat
                        )
                    }
                }
            } else {
                VisualizerStageCard(
                    captureStateFlow = captureStateFlow,
                    settings = settings,
                    isProjectionArmed = isProjectionArmed,
                    isProjectMediaAllowedBySystem = isProjectMediaAllowedBySystem,
                    previewTargetPath = previewTargetPath,
                    onToggleCapture = onToggleCapture
                )

                AnimatedVisibility(
                    visible = latestRecording != null && !isCapturing,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    latestRecording?.let { item ->
                        LatestRecordingQuickPlayer(
                            item = item,
                            playbackStateFlow = playbackStateFlow,
                            onTogglePlay = { onTogglePlayLatest(item) },
                            onTrim = { onTrimLatest(item) },
                            onSeek = onSeekPlayback,
                            onOpenLibrary = onOpenRecordings
                        )
                    }
                }

                FormatSelectorSection(
                    settings = settings,
                    enabled = !sourceLocked,
                    onSelectFormat = onSelectFormat
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private fun sourceIcon(source: AudioSourceOption): ImageVector {
    return when (source) {
        AudioSourceOption.SYSTEM_ONLY -> Icons.Rounded.MicOff
        AudioSourceOption.MICROPHONE -> Icons.Rounded.Mic
        AudioSourceOption.EXTERNAL_MIC -> Icons.Rounded.HeadsetMic
        AudioSourceOption.SYSTEM_AND_MIC -> Icons.Rounded.RecordVoiceOver
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AudioSourceSelectorBanner(
    selectedSource: AudioSourceOption,
    preferredExternalMicId: Int?,
    connectedExternalMics: List<ExternalMicDevice>,
    keepSessionAlive: Boolean,
    isProjectionArmed: Boolean,
    isProjectMediaAllowedBySystem: Boolean,
    isGrantingRoot: Boolean,
    sourceSelectionEnabled: Boolean,
    hasAudioPermission: Boolean,
    hasOverlayPermission: Boolean,
    onSelectAudioSource: (AudioSourceOption) -> Unit,
    onSelectExternalMic: (Int?) -> Unit,
    onToggleKeepSessionAlive: (Boolean) -> Unit,
    onGrantRootAccess: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit
) {
    val studioColors = LocalStudioColors.current
    val isAndroid10Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    var showSourceSheet by remember { mutableStateOf(false) }

    val activeExternalMic = remember(connectedExternalMics, preferredExternalMicId) {
        connectedExternalMics.firstOrNull { it.id == preferredExternalMicId }
            ?: connectedExternalMics.firstOrNull()
    }

    val badgeColor = when (selectedSource) {
        AudioSourceOption.SYSTEM_ONLY -> studioColors.successAccent
        AudioSourceOption.MICROPHONE -> studioColors.waveSecondary
        AudioSourceOption.EXTERNAL_MIC -> if (activeExternalMic != null) studioColors.successAccent else MaterialTheme.colorScheme.error
        AudioSourceOption.SYSTEM_AND_MIC -> studioColors.wavePrimary
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, studioColors.subtleBorder.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = sourceSelectionEnabled) { showSourceSheet = true }
                    .padding(vertical = 2.dp)
                    .testTag("audio_source_menu_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(badgeColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = sourceIcon(selectedSource),
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = selectedSource.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        if (selectedSource.requiresMediaProjection && (isProjectionArmed || isProjectMediaAllowedBySystem)) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = studioColors.successAccent.copy(alpha = 0.16f),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = if (isProjectMediaAllowedBySystem) "Root Bypass" else "No Prompt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = studioColors.successAccent,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        } else if (selectedSource == AudioSourceOption.EXTERNAL_MIC) {
                            val hasMic = activeExternalMic != null
                            val pillColor = if (hasMic) studioColors.successAccent else MaterialTheme.colorScheme.error
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = pillColor.copy(alpha = 0.16f),
                                modifier = Modifier.align(Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = if (hasMic) "Mic Ready" else "Not Connected",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pillColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    val subtitleText = when {
                        !isAndroid10Plus && selectedSource.requiresMediaProjection ->
                            "System playback capture requires Android 10 (API 29) or newer."
                        selectedSource == AudioSourceOption.EXTERNAL_MIC && activeExternalMic != null ->
                            "Active input: ${activeExternalMic.name} (${activeExternalMic.typeLabel})"
                        selectedSource == AudioSourceOption.EXTERNAL_MIC ->
                            "Connect a USB-C, 3.5mm wired, or Bluetooth mic to record."
                        selectedSource == AudioSourceOption.SYSTEM_AND_MIC && activeExternalMic != null ->
                            "Mixing system playback + ${activeExternalMic.name}."
                        else -> selectedSource.description
                    }

                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, studioColors.subtleBorder.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "Source",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Choose audio source",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (!hasAudioPermission || !hasOverlayPermission) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!hasAudioPermission) {
                        Button(
                            onClick = onRequestAudioPermission,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("grant_audio_permission_button")
                        ) {
                            Text(
                                text = "Enable Audio Access",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (!hasOverlayPermission) {
                        Button(
                            onClick = onRequestOverlayPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("grant_overlay_permission_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(15.dp)
                                    .padding(end = 2.dp)
                            )
                            Text(
                                text = "Allow Overlay",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSourceSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSourceSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Select Audio Source",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Choose what WaveCap records and configure external mics or zero-prompt capture.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AudioSourceOption.entries.forEach { option ->
                    val isSelected = option == selectedSource
                    val accent = when (option) {
                        AudioSourceOption.SYSTEM_ONLY -> studioColors.successAccent
                        AudioSourceOption.MICROPHONE -> studioColors.waveSecondary
                        AudioSourceOption.EXTERNAL_MIC -> if (connectedExternalMics.isNotEmpty()) studioColors.successAccent else studioColors.waveSecondary
                        AudioSourceOption.SYSTEM_AND_MIC -> studioColors.wavePrimary
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            accent.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) accent else studioColors.subtleBorder.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onSelectAudioSource(option)
                                if (option != AudioSourceOption.EXTERNAL_MIC) {
                                    showSourceSheet = false
                                }
                            }
                            .testTag("source_option_${option.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = sourceIcon(option),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = option.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                    if (option == AudioSourceOption.EXTERNAL_MIC) {
                                        val count = connectedExternalMics.size
                                        val pillColor = if (count > 0) studioColors.successAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = pillColor.copy(alpha = 0.14f),
                                            modifier = Modifier.align(Alignment.CenterVertically)
                                        ) {
                                            Text(
                                                text = if (count > 0) "$count Connected" else "No External Mic",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = pillColor,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                // Connected External Microphones Picker
                if (connectedExternalMics.isNotEmpty() || selectedSource.prefersExternalMic) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, studioColors.subtleBorder.copy(alpha = 0.65f)),
                        modifier = Modifier.testTag("external_mic_picker_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.HeadsetMic,
                                    contentDescription = null,
                                    tint = studioColors.waveSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "External Microphone Device",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (connectedExternalMics.isEmpty()) {
                                Text(
                                    text = "No external mic detected right now. Plug in a USB-C mic, 3.5mm headset, or connect a Bluetooth mic and it will appear here automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = preferredExternalMicId == null,
                                        onClick = {
                                            onSelectExternalMic(null)
                                            if (!selectedSource.prefersExternalMic) {
                                                onSelectAudioSource(AudioSourceOption.EXTERNAL_MIC)
                                            }
                                            showSourceSheet = false
                                        },
                                        label = {
                                            Text(
                                                text = "Auto (First Connected)",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingIcon = if (preferredExternalMicId == null) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = studioColors.successAccent.copy(alpha = 0.18f),
                                            selectedLabelColor = studioColors.successAccent,
                                            selectedLeadingIconColor = studioColors.successAccent
                                        ),
                                        modifier = Modifier.testTag("external_mic_chip_auto")
                                    )

                                    connectedExternalMics.forEach { device ->
                                        val chipSelected = preferredExternalMicId == device.id
                                        FilterChip(
                                            selected = chipSelected,
                                            onClick = {
                                                onSelectExternalMic(device.id)
                                                if (!selectedSource.prefersExternalMic) {
                                                    onSelectAudioSource(AudioSourceOption.EXTERNAL_MIC)
                                                }
                                                showSourceSheet = false
                                            },
                                            label = {
                                                Text(
                                                    text = if (device.name.equals(device.typeLabel, ignoreCase = true)) {
                                                        device.name
                                                    } else {
                                                        "${device.name} (${device.typeLabel})"
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            leadingIcon = if (chipSelected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            } else null,
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = studioColors.successAccent.copy(alpha = 0.18f),
                                                selectedLabelColor = studioColors.successAccent,
                                                selectedLeadingIconColor = studioColors.successAccent
                                            ),
                                            modifier = Modifier.testTag("external_mic_chip_${device.id}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Zero-Prompt Session & One-Time Root Setup Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, studioColors.subtleBorder.copy(alpha = 0.65f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = studioColors.waveSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Keep Session Armed (No Repeat Prompts)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Approve once and record unlimited times without asking again",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = keepSessionAlive,
                                onCheckedChange = onToggleKeepSessionAlive
                            )
                        }

                        Button(
                            onClick = onGrantRootAccess,
                            enabled = !isGrantingRoot && !isProjectMediaAllowedBySystem,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isProjectMediaAllowedBySystem) {
                                    studioColors.successAccent.copy(alpha = 0.2f)
                                } else {
                                    studioColors.wavePrimary
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("sheet_grant_root_button")
                        ) {
                            Icon(
                                imageVector = if (isProjectMediaAllowedBySystem) {
                                    Icons.Rounded.VerifiedUser
                                } else {
                                    Icons.Rounded.AdminPanelSettings
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = when {
                                    isProjectMediaAllowedBySystem -> "Root Bypass Active (Silent Capture)"
                                    isGrantingRoot -> "Requesting Root (su)…"
                                    else -> "Use Root Once to Disable Prompt Forever"
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LatestRecordingQuickPlayer(
    item: RecordingItem,
    playbackStateFlow: StateFlow<PlaybackState>,
    onTogglePlay: () -> Unit,
    onTrim: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenLibrary: () -> Unit
) {
    val playbackState by playbackStateFlow.collectAsStateWithLifecycle()
    val studioColors = LocalStudioColors.current
    val isActive = playbackState.activeRecordingId == item.id
    val isPlaying = isActive && playbackState.isPlaying
    val duration = if (isActive && playbackState.durationMs > 0L) playbackState.durationMs else item.durationMs.coerceAtLeast(1L)
    val position = if (isActive) playbackState.positionMs else 0L

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isActive) studioColors.wavePrimary else studioColors.subtleBorder.copy(alpha = 0.7f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("latest_recording_quick_player")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(studioColors.wavePrimary)
                        .testTag("latest_recording_play_button")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause latest recording" else "Play latest recording",
                        tint = Color.White
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Latest Recording",
                        style = MaterialTheme.typography.labelSmall,
                        color = studioColors.successAccent
                    )
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.format.shortLabel} • ${Formatters.formatDuration(duration)} • ${Formatters.formatBytes(item.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onTrim,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("latest_recording_trim_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCut,
                        contentDescription = "Trim latest recording",
                        tint = studioColors.waveSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                TextButton(onClick = onOpenLibrary) {
                    Text("All")
                }
            }

            if (isActive) {
                val progress = (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                Slider(
                    value = progress,
                    onValueChange = { fraction -> onSeek((fraction * duration).toLong()) },
                    colors = SliderDefaults.colors(
                        thumbColor = studioColors.wavePrimary,
                        activeTrackColor = studioColors.wavePrimary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.height(24.dp)
                )
            }
        }
    }
}

@Composable
private fun VisualizerStageCard(
    captureStateFlow: StateFlow<CaptureState>,
    settings: RecorderSettings,
    isProjectionArmed: Boolean,
    isProjectMediaAllowedBySystem: Boolean,
    previewTargetPath: String,
    onToggleCapture: () -> Unit
) {
    val captureState by captureStateFlow.collectAsStateWithLifecycle()
    val studioColors = LocalStudioColors.current
    val capturing = captureState as? CaptureState.Capturing
    val isCapturing = capturing != null
    val isFinalizing = captureState is CaptureState.Finalizing
    val isInstantReady = !settings.audioSource.requiresMediaProjection || isProjectionArmed || isProjectMediaAllowedBySystem

    val borderColor by animateColorAsState(
        targetValue = if (isCapturing) {
            studioColors.wavePrimary.copy(alpha = 0.65f)
        } else {
            studioColors.subtleBorder.copy(alpha = 0.7f)
        },
        label = "stageBorder"
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surface,
                            studioColors.surfaceElevated.copy(alpha = 0.6f)
                        )
                    )
                )
                .padding(horizontal = 20.dp, vertical = 22.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = when {
                            isCapturing -> studioColors.wavePrimary.copy(alpha = 0.16f)
                            isInstantReady -> studioColors.successAccent.copy(alpha = 0.14f)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isCapturing -> studioColors.wavePrimary
                                            isFinalizing || isInstantReady -> studioColors.successAccent
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                            )
                            Text(
                                text = when {
                                    isCapturing -> "CAPTURING ${capturing!!.source.shortLabel.uppercase()}"
                                    isFinalizing -> "SAVING FILE"
                                    isInstantReady -> "INSTANT READY • ${settings.audioSource.shortLabel.uppercase()}"
                                    else -> "READY • ${settings.audioSource.shortLabel.uppercase()}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    isCapturing -> studioColors.wavePrimary
                                    isInstantReady -> studioColors.successAccent
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    val qualityTag = if (settings.format == AudioFormatOption.WAV) {
                        "${settings.format.shortLabel} • ${settings.sampleRate.label}"
                    } else if (settings.format == AudioFormatOption.OGG) {
                        "${settings.format.shortLabel} • 48.0 kHz"
                    } else {
                        "${settings.format.shortLabel} • ${settings.bitrate.label}"
                    }

                    Text(
                        text = qualityTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }

                Text(
                    text = Formatters.formatStopwatch(capturing?.elapsedMs ?: 0L),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("capture_timer_text")
                )

                AcousticSpectrumCanvas(
                    spectrumLevels = capturing?.spectrumLevels ?: emptyList(),
                    isCapturing = isCapturing,
                    peakLevel = capturing?.peakLevel ?: 0f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = studioColors.waveSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = capturing?.targetFolderDisplay ?: previewTargetPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = Formatters.formatBytes(capturing?.capturedBytes ?: 0L),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                PulseRecordButton(
                    isCapturing = isCapturing,
                    isFinalizing = isFinalizing,
                    onClick = onToggleCapture
                )

                Text(
                    text = when {
                        isFinalizing -> "Finalizing & saving to Music…"
                        isCapturing -> "Tap to stop and save recording"
                        isInstantReady -> "Tap to start instant recording (no prompt)"
                        else -> "Tap to record ${settings.audioSource.shortLabel.lowercase()}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FormatSelectorSection(
    settings: RecorderSettings,
    enabled: Boolean,
    onSelectFormat: (AudioFormatOption) -> Unit
) {
    val studioColors = LocalStudioColors.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = studioColors.wavePrimary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Output Format",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Text(
                text = if (enabled) "Choose storage vs lossless" else "Locked while recording",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        AudioFormatOption.entries.forEach { option ->
            val selected = settings.format == option
            val containerColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "formatCardColor"
            )
            val borderColor by animateColorAsState(
                targetValue = if (selected) {
                    studioColors.wavePrimary
                } else {
                    studioColors.subtleBorder.copy(alpha = 0.7f)
                },
                label = "formatBorderColor"
            )

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = containerColor,
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = enabled) { onSelectFormat(option) }
                    .testTag("format_option_${option.extension}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) {
                                    studioColors.wavePrimary.copy(alpha = 0.18f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = if (selected) studioColors.wavePrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = option.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (option.isLossless) {
                                    studioColors.waveSecondary.copy(alpha = 0.18f)
                                } else {
                                    studioColors.successAccent.copy(alpha = 0.16f)
                                },
                                modifier = Modifier.align(Alignment.CenterVertically)
                            ) {
                                Text(
                                    text = option.storageHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (option.isLossless) {
                                        studioColors.waveSecondary
                                    } else {
                                        studioColors.successAccent
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = option.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Selected",
                            tint = studioColors.wavePrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorCalloutCard(
    message: String,
    onDismiss: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
        }
    }
}
