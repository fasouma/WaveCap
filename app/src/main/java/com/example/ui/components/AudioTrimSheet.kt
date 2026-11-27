package com.example.ui.components

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.AudioTrimmer
import com.example.model.RecordingItem
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioColors
import com.example.util.Formatters
import kotlinx.coroutines.delay
import kotlin.math.abs

private enum class DragTarget {
    START_HANDLE,
    END_HANDLE,
    PLAYHEAD
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTrimSheet(
    item: RecordingItem,
    isSavingTrim: Boolean,
    onDismiss: () -> Unit,
    onSaveTrim: (startMs: Long, endMs: Long, overwriteOriginal: Boolean) -> Unit
) {
    val context = LocalContext.current
    val studioColors = LocalStudioColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var totalDurationMs by remember(item.id) {
        mutableLongStateOf(item.durationMs.coerceAtLeast(1000L))
    }
    var startMs by remember(item.id) { mutableLongStateOf(0L) }
    var endMs by remember(item.id) { mutableLongStateOf(totalDurationMs) }
    var playheadMs by remember(item.id) { mutableLongStateOf(0L) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var waveformPeaks by remember(item.id) { mutableStateOf<List<Float>>(emptyList()) }

    val minSelectionMs = 150L

    // Dedicated preview MediaPlayer for accurate trim auditioning
    val previewPlayer = remember(item.id) {
        runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, item.uri)
                prepare()
                val actualDur = duration.toLong()
                if (actualDur > 100L) {
                    totalDurationMs = actualDur
                    endMs = actualDur
                }
                setOnCompletionListener {
                    isPreviewPlaying = false
                    playheadMs = startMs
                }
            }
        }.getOrNull()
    }

    DisposableEffect(previewPlayer) {
        onDispose {
            runCatching { previewPlayer?.stop() }
            runCatching { previewPlayer?.release() }
        }
    }

    LaunchedEffect(item.id) {
        waveformPeaks = AudioTrimmer.extractWaveformPeaks(
            context = context,
            uri = item.uri,
            format = item.format,
            barCount = 72
        )
    }

    // Monitor preview playback and stop cleanly when reaching endMs
    LaunchedEffect(isPreviewPlaying, startMs, endMs) {
        while (isPreviewPlaying && previewPlayer != null) {
            val currentPos = runCatching { previewPlayer.currentPosition.toLong() }.getOrDefault(startMs)
            if (currentPos >= endMs) {
                runCatching {
                    previewPlayer.pause()
                    previewPlayer.seekTo(startMs.toInt())
                }
                playheadMs = startMs
                isPreviewPlaying = false
                break
            } else {
                playheadMs = currentPos.coerceIn(startMs, endMs)
            }
            delay(25L)
        }
    }

    fun updateStart(newStart: Long) {
        val clamped = newStart.coerceIn(0L, (endMs - minSelectionMs).coerceAtLeast(0L))
        startMs = clamped
        if (playheadMs < clamped) {
            playheadMs = clamped
            runCatching { previewPlayer?.seekTo(clamped.toInt()) }
        }
    }

    fun updateEnd(newEnd: Long) {
        val clamped = newEnd.coerceIn((startMs + minSelectionMs).coerceAtMost(totalDurationMs), totalDurationMs)
        endMs = clamped
        if (playheadMs > clamped) {
            playheadMs = clamped
            runCatching { previewPlayer?.seekTo(clamped.toInt()) }
        }
    }

    fun togglePreview() {
        val player = previewPlayer ?: return
        if (isPreviewPlaying) {
            runCatching { player.pause() }
            isPreviewPlaying = false
        } else {
            val startFrom = if (playheadMs < startMs || playheadMs >= endMs - 80L) startMs else playheadMs
            runCatching {
                player.seekTo(startFrom.toInt())
                player.start()
                playheadMs = startFrom
                isPreviewPlaying = true
            }
        }
    }

    val selectedDurationMs = (endMs - startMs).coerceAtLeast(0L)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(studioColors.wavePrimary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCut,
                        contentDescription = null,
                        tint = studioColors.wavePrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Precision Audio Trimmer",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = item.format.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = studioColors.waveSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Precise Time Readout Grid (Start, Selection Duration, End, Playhead)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PreciseTimeBadge(
                    label = "START",
                    timeText = Formatters.formatPreciseTime(startMs),
                    accentColor = studioColors.wavePrimary,
                    modifier = Modifier.weight(1f)
                )
                PreciseTimeBadge(
                    label = "SELECTED",
                    timeText = Formatters.formatPreciseTime(selectedDurationMs),
                    accentColor = studioColors.successAccent,
                    modifier = Modifier.weight(1f)
                )
                PreciseTimeBadge(
                    label = "END",
                    timeText = Formatters.formatPreciseTime(endMs),
                    accentColor = studioColors.waveSecondary,
                    modifier = Modifier.weight(1f)
                )
            }

            // Interactive Waveform Trim Canvas
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, studioColors.subtleBorder.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Playhead: ${Formatters.formatPreciseTime(playheadMs)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Total: ${Formatters.formatPreciseTime(totalDurationMs)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    WaveformTrimScrubber(
                        peaks = waveformPeaks,
                        totalDurationMs = totalDurationMs,
                        startMs = startMs,
                        endMs = endMs,
                        playheadMs = playheadMs,
                        onStartChange = ::updateStart,
                        onEndChange = ::updateEnd,
                        onPlayheadScrub = { newPos ->
                            val clamped = newPos.coerceIn(startMs, endMs)
                            playheadMs = clamped
                            runCatching { previewPlayer?.seekTo(clamped.toInt()) }
                        }
                    )

                    Text(
                        text = "Drag the coral (Start) and amber (End) handles, or tap inside to move the playhead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Fine-Tune Controls (100ms and 1.0s precision nudges)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FineTuneControlCard(
                    title = "Start Point",
                    accentColor = studioColors.wavePrimary,
                    onNudge = { deltaMs -> updateStart(startMs + deltaMs) },
                    modifier = Modifier.weight(1f)
                )
                FineTuneControlCard(
                    title = "End Point",
                    accentColor = studioColors.waveSecondary,
                    onNudge = { deltaMs -> updateEnd(endMs + deltaMs) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Preview Playback Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = ::togglePreview,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("trim_preview_play_button")
                ) {
                    Icon(
                        imageVector = if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = studioColors.wavePrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(if (isPreviewPlaying) "Pause Preview" else "Preview Selection")
                }

                IconButton(
                    onClick = {
                        updateStart(0L)
                        updateEnd(totalDurationMs)
                        playheadMs = 0L
                        runCatching { previewPlayer?.seekTo(0) }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .testTag("trim_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = "Reset trim bounds",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Save Actions: Save as Copy vs Overwrite Original
            if (isSavingTrim) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Spacer(modifier = Modifier.size(12.dp))
                    Text(
                        text = "Trimming & saving audio…",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isPreviewPlaying) togglePreview()
                            onSaveTrim(startMs, endMs, true)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("trim_overwrite_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Overwrite")
                    }

                    Button(
                        onClick = {
                            if (isPreviewPlaying) togglePreview()
                            onSaveTrim(startMs, endMs, false)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .height(48.dp)
                            .testTag("trim_save_copy_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAs,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Save as Copy")
                    }
                }
            }
        }
    }
}

@Composable
private fun PreciseTimeBadge(
    label: String,
    timeText: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = 0.11f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun FineTuneControlCard(
    title: String,
    accentColor: Color,
    onNudge: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val studioColors = LocalStudioColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, studioColors.subtleBorder.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(-1000L to "-1s", -100L to "-.1s", 100L to "+.1s", 1000L to "+1s").forEach { (delta, label) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        onClick = { onNudge(delta) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveformTrimScrubber(
    peaks: List<Float>,
    totalDurationMs: Long,
    startMs: Long,
    endMs: Long,
    playheadMs: Long,
    onStartChange: (Long) -> Unit,
    onEndChange: (Long) -> Unit,
    onPlayheadScrub: (Long) -> Unit
) {
    val studioColors = LocalStudioColors.current
    val startColor = studioColors.wavePrimary
    val endColor = studioColors.waveSecondary
    val activeWaveColor = studioColors.wavePrimary
    val inactiveWaveColor = MaterialTheme.colorScheme.outline
    val playheadColor = studioColors.successAccent
    val shadeColor = Color.Black.copy(alpha = 0.42f)

    var activeDragTarget by remember { mutableStateOf(DragTarget.PLAYHEAD) }

    val safeDuration = totalDurationMs.coerceAtLeast(1L).toFloat()
    val fallbackPeaks = remember { List(64) { 0.35f } }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(totalDurationMs) {
                detectTapGestures { offset ->
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    val fraction = (offset.x / widthPx).coerceIn(0f, 1f)
                    val tappedMs = (fraction * totalDurationMs).toLong()
                    onPlayheadScrub(tappedMs)
                }
            }
            .pointerInput(totalDurationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val startHandleX = (startMs / safeDuration) * widthPx
                        val endHandleX = (endMs / safeDuration) * widthPx
                        val touchSlopPx = 36.dp.toPx()

                        val distStart = abs(startOffset.x - startHandleX)
                        val distEnd = abs(startOffset.x - endHandleX)

                        activeDragTarget = when {
                            distStart <= distEnd && distStart <= touchSlopPx -> DragTarget.START_HANDLE
                            distEnd < distStart && distEnd <= touchSlopPx -> DragTarget.END_HANDLE
                            else -> DragTarget.PLAYHEAD
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val fraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                        val targetMs = (fraction * totalDurationMs).toLong()
                        when (activeDragTarget) {
                            DragTarget.START_HANDLE -> onStartChange(targetMs)
                            DragTarget.END_HANDLE -> onEndChange(targetMs)
                            DragTarget.PLAYHEAD -> onPlayheadScrub(targetMs)
                        }
                    }
                )
            }
            .testTag("waveform_trim_canvas")
    ) {
        val w = size.width
        val h = size.height
        val centerY = h / 2f

        val startX = ((startMs.toFloat() / safeDuration) * w).coerceIn(0f, w)
        val endX = ((endMs.toFloat() / safeDuration) * w).coerceIn(startX, w)
        val playheadX = ((playheadMs.toFloat() / safeDuration) * w).coerceIn(startX, endX)

        // Draw waveform bars
        val barList = if (peaks.isNotEmpty()) peaks else fallbackPeaks
        val barCount = barList.size
        val slotWidth = w / barCount
        val barWidth = (slotWidth * 0.58f).coerceIn(2.dp.toPx(), 8.dp.toPx())
        val maxHalfHeight = h * 0.40f

        for (i in 0 until barCount) {
            val x = i * slotWidth + (slotWidth - barWidth) / 2f
            val barCenter = x + barWidth / 2f
            val isInside = barCenter in startX..endX
            val amp = barList[i].coerceIn(0.08f, 1f)
            val halfH = (amp * maxHalfHeight).coerceAtLeast(3.dp.toPx())

            drawRoundRect(
                color = if (isInside) activeWaveColor else inactiveWaveColor.copy(alpha = 0.45f),
                topLeft = Offset(x, centerY - halfH),
                size = Size(barWidth, halfH * 2f),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }

        // Dim excluded left & right regions
        if (startX > 0f) {
            drawRect(
                color = shadeColor,
                topLeft = Offset(0f, 0f),
                size = Size(startX, h)
            )
        }
        if (endX < w) {
            drawRect(
                color = shadeColor,
                topLeft = Offset(endX, 0f),
                size = Size(w - endX, h)
            )
        }

        // Selection top/bottom frame lines
        val strokePx = 2.dp.toPx()
        drawLine(
            color = startColor.copy(alpha = 0.75f),
            start = Offset(startX, strokePx),
            end = Offset(endX, strokePx),
            strokeWidth = strokePx
        )
        drawLine(
            color = endColor.copy(alpha = 0.75f),
            start = Offset(startX, h - strokePx),
            end = Offset(endX, h - strokePx),
            strokeWidth = strokePx
        )

        // Playhead line
        drawLine(
            color = playheadColor,
            start = Offset(playheadX, 0f),
            end = Offset(playheadX, h),
            strokeWidth = 2.5.dp.toPx()
        )
        drawCircle(
            color = playheadColor,
            radius = 5.dp.toPx(),
            center = Offset(playheadX, 8.dp.toPx())
        )

        // Start Handle (Left Coral Grip)
        val handleW = 14.dp.toPx()
        val handleH = 38.dp.toPx()
        drawLine(
            color = startColor,
            start = Offset(startX, 0f),
            end = Offset(startX, h),
            strokeWidth = 3.dp.toPx()
        )
        drawRoundRect(
            color = startColor,
            topLeft = Offset((startX - handleW / 2f).coerceIn(0f, w - handleW), centerY - handleH / 2f),
            size = Size(handleW, handleH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )

        // End Handle (Right Amber Grip)
        drawLine(
            color = endColor,
            start = Offset(endX, 0f),
            end = Offset(endX, h),
            strokeWidth = 3.dp.toPx()
        )
        drawRoundRect(
            color = endColor,
            topLeft = Offset((endX - handleW / 2f).coerceIn(0f, w - handleW), centerY - handleH / 2f),
            size = Size(handleW, handleH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
    }
}
