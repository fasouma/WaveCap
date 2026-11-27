package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.CaptureRuntimeState
import com.example.model.AudioFormatOption
import com.example.model.BitrateOption
import com.example.model.RecorderSettings
import com.example.model.SampleRateOption
import com.example.model.ThemeMode
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioColors
import com.example.util.RootPrivilegeManager

@Composable
fun SettingsScreen(
    settings: RecorderSettings,
    previewTargetPath: String,
    hasOverlayPermission: Boolean,
    isOverlayRunning: Boolean,
    isProjectionArmed: Boolean,
    isProjectMediaAllowedBySystem: Boolean,
    isGrantingRoot: Boolean,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectFormat: (AudioFormatOption) -> Unit,
    onSelectBitrate: (BitrateOption) -> Unit,
    onSelectSampleRate: (SampleRateOption) -> Unit,
    onToggleOrganizeByDate: (Boolean) -> Unit,
    onToggleKeepSessionAlive: (Boolean) -> Unit,
    onGrantRootAccess: () -> Unit,
    onReleaseArmedSession: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val studioColors = LocalStudioColors.current
    val adbCommand = RootPrivilegeManager.buildAdbGrantCommand(context.packageName)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Zero-Prompt Capture & One-Time Root Setup
            SettingsSectionCard(
                icon = Icons.Rounded.Bolt,
                title = "Zero-Prompt Capture & Root Setup",
                subtitle = "Eliminate repeated screen-capture prompts when recording internal audio"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggleKeepSessionAlive(!settings.keepSessionAlive) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Keep capture session armed",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Keeps the first authorized session active in standby so all subsequent recordings start immediately without prompting",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.keepSessionAlive,
                            onCheckedChange = onToggleKeepSessionAlive,
                            modifier = Modifier.testTag("settings_keep_session_switch")
                        )
                    }

                    if (isProjectionArmed) {
                        OutlinedButton(
                            onClick = onReleaseArmedSession,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Disconnect Active Standby Session")
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "One-Time Root / ADB Permanent Grant",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Granting PROJECT_MEDIA = allow in Android AppOps once via Root (su) or ADB permanently disables the system confirmation prompt.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Button(
                                onClick = onGrantRootAccess,
                                enabled = !isGrantingRoot && !isProjectMediaAllowedBySystem,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isProjectMediaAllowedBySystem) {
                                        studioColors.successAccent
                                    } else {
                                        studioColors.wavePrimary
                                    }
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_grant_root_button")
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
                                        isProjectMediaAllowedBySystem -> "Permanent Root Bypass Active"
                                        isGrantingRoot -> "Running su appops grant…"
                                        else -> "Grant Permanent Access via Root (One-Time)"
                                    }
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = adbCommand,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFontFamily
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("ADB Command", adbCommand))
                                            CaptureRuntimeState.emitEvent("Copied ADB command to clipboard")
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy ADB command",
                                            tint = studioColors.waveSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Appearance & Dark Mode
            SettingsSectionCard(
                icon = Icons.Rounded.DarkMode,
                title = "Appearance & Visibility",
                subtitle = "Switch between high-contrast Obsidian Dark and Daylight Studio themes"
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ThemeMode.entries.size
                            ),
                            selected = settings.themeMode == mode,
                            onClick = { onSelectTheme(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("settings_theme_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            // Audio Format & Quality
            SettingsSectionCard(
                icon = Icons.Rounded.AudioFile,
                title = "Format & Encoding Quality",
                subtitle = "Choose compressed formats for long sessions or lossless WAV for editing"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AudioFormatOption.entries.forEachIndexed { index, format ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = AudioFormatOption.entries.size
                                ),
                                selected = settings.format == format,
                                onClick = { onSelectFormat(format) },
                                label = { Text(format.shortLabel) },
                                modifier = Modifier.testTag("settings_format_${format.extension}")
                            )
                        }
                    }

                    if (settings.format != AudioFormatOption.WAV) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Bitrate",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                BitrateOption.entries.forEachIndexed { index, bitrate ->
                                    SegmentedButton(
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = index,
                                            count = BitrateOption.entries.size
                                        ),
                                        selected = settings.bitrate == bitrate,
                                        onClick = { onSelectBitrate(bitrate) },
                                        label = { Text(bitrate.label) }
                                    )
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Sample Rate",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SampleRateOption.entries.forEachIndexed { index, rate ->
                                SegmentedButton(
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = SampleRateOption.entries.size
                                    ),
                                    selected = settings.sampleRate == rate,
                                    onClick = { onSelectSampleRate(rate) },
                                    label = { Text(rate.label) }
                                )
                            }
                        }
                    }
                }
            }

            // Music Folder & Auto-Organization
            SettingsSectionCard(
                icon = Icons.Rounded.CreateNewFolder,
                title = "Music Folder & Date Organization",
                subtitle = "Recordings save directly to internal shared storage inside Music/WaveCap"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggleOrganizeByDate(!settings.organizeByDate) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Auto-organize by date folder",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Creates dated subfolders (YYYY-MM-DD) with timestamped filenames",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.organizeByDate,
                            onCheckedChange = onToggleOrganizeByDate,
                            modifier = Modifier.testTag("settings_organize_by_date_switch")
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = studioColors.waveSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "$previewTargetPath/WaveCap_2026-11-13_12-00-00.${settings.format.extension}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Floating Overlay Button
            SettingsSectionCard(
                icon = Icons.Rounded.PictureInPictureAlt,
                title = "Floating Overlay Control",
                subtitle = "Keep a compact record/stop pill floating above other apps"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!hasOverlayPermission) {
                        Text(
                            text = "Grant \"Display over other apps\" so WaveCap can float a small record/stop pill above games, browsers, and media players.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onRequestOverlayPermission,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_grant_overlay_button")
                        ) {
                            Text("Grant Overlay Permission")
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onToggleOverlay(!(settings.overlayEnabled && isOverlayRunning)) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Show floating record button",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Drag anywhere along screen edges; tap to start or stop capture",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.overlayEnabled && isOverlayRunning,
                                onCheckedChange = onToggleOverlay,
                                modifier = Modifier.testTag("settings_overlay_switch")
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    val studioColors = LocalStudioColors.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, studioColors.subtleBorder.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(studioColors.wavePrimary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = studioColors.wavePrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}
