package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode
import com.example.ui.theme.LocalStudioColors
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun StudioTopBar(
    themeMode: ThemeMode,
    isOverlayEnabled: Boolean,
    isOverlayRunning: Boolean,
    onCycleTheme: () -> Unit,
    onToggleOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studioColors = LocalStudioColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(studioColors.wavePrimary, studioColors.waveSecondary)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(10.dp, 18.dp, 13.dp).forEach { h ->
                        Box(
                            modifier = Modifier
                                .size(width = 3.dp, height = h)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            }
            Text(
                text = "WaveCap",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Floating Overlay Quick Toggle Pill
            val overlayActive = isOverlayEnabled && isOverlayRunning
            val chipBg by animateColorAsState(
                targetValue = if (overlayActive) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                label = "overlayChipBg"
            )
            val chipContent by animateColorAsState(
                targetValue = if (overlayActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                label = "overlayChipContent"
            )

            Surface(
                shape = CircleShape,
                color = chipBg,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onToggleOverlay)
                    .testTag("top_bar_overlay_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = null,
                        tint = chipContent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (overlayActive) "Overlay On" else "Overlay",
                        style = MaterialTheme.typography.labelMedium,
                        color = chipContent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Theme Quick Switcher
            val themeIcon = when (themeMode) {
                ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                ThemeMode.DARK -> Icons.Rounded.DarkMode
                ThemeMode.LIGHT -> Icons.Rounded.LightMode
            }
            IconButton(
                onClick = onCycleTheme,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("theme_cycle_button")
            ) {
                Icon(
                    imageVector = themeIcon,
                    contentDescription = "Switch theme (${themeMode.label})",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun AcousticSpectrumCanvas(
    spectrumLevels: List<Float>,
    isCapturing: Boolean,
    peakLevel: Float,
    modifier: Modifier = Modifier
) {
    val studioColors = LocalStudioColors.current
    val infiniteTransition = rememberInfiniteTransition(label = "idleWave")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "idlePhase"
    )

    val animatedPeak by animateFloatAsState(
        targetValue = if (isCapturing) peakLevel else 0.12f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "peakGlow"
    )

    val primaryColor = studioColors.wavePrimary
    val secondaryColor = studioColors.waveSecondary
    val mutedColor = MaterialTheme.colorScheme.outline

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
    ) {
        val barCount = spectrumLevels.size.coerceAtLeast(24)
        val totalWidth = size.width
        val centerY = size.height / 2f

        // Subtle ambient center glow while recording
        if (isCapturing || animatedPeak > 0.14f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = (0.24f * animatedPeak).coerceIn(0.05f, 0.28f)),
                        Color.Transparent
                    ),
                    center = Offset(totalWidth / 2f, centerY),
                    radius = size.height * 0.85f
                ),
                radius = size.height * 0.85f,
                center = Offset(totalWidth / 2f, centerY)
            )
        }

        // Center baseline rule
        drawLine(
            color = mutedColor.copy(alpha = 0.28f),
            start = Offset(0f, centerY),
            end = Offset(totalWidth, centerY),
            strokeWidth = 1.dp.toPx()
        )

        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.56f).coerceIn(3.dp.toPx(), 10.dp.toPx())
        val maxHalfHeight = (size.height * 0.44f)

        for (i in 0 until barCount) {
            val fraction = i.toFloat() / (barCount - 1).coerceAtLeast(1)
            val envelope = 0.45f + 0.55f * sin(fraction * PI).toFloat()

            val level = if (isCapturing && i < spectrumLevels.size) {
                spectrumLevels[i].coerceIn(0.06f, 1f)
            } else {
                val idleWave = 0.10f + 0.08f * sin(phase + i * 0.35f)
                idleWave.coerceIn(0.05f, 0.25f)
            }

            val barHalfHeight = (level * envelope * maxHalfHeight).coerceAtLeast(3.dp.toPx())
            val x = i * slotWidth + (slotWidth - barWidth) / 2f

            val barColor = if (isCapturing) {
                Brush.verticalGradient(
                    colors = listOf(secondaryColor, primaryColor, secondaryColor),
                    startY = centerY - barHalfHeight,
                    endY = centerY + barHalfHeight
                )
            } else {
                Brush.verticalGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.42f),
                        mutedColor.copy(alpha = 0.55f),
                        primaryColor.copy(alpha = 0.42f)
                    ),
                    startY = centerY - barHalfHeight,
                    endY = centerY + barHalfHeight
                )
            }

            drawRoundRect(
                brush = barColor,
                topLeft = Offset(x, centerY - barHalfHeight),
                size = Size(barWidth, barHalfHeight * 2f),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun PulseRecordButton(
    isCapturing: Boolean,
    isFinalizing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studioColors = LocalStudioColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val buttonScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "recordButtonScale"
    )

    val innerSize by animateDpAsState(
        targetValue = if (isCapturing) 28.dp else 32.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "innerShapeSize"
    )

    val innerCorner by animateDpAsState(
        targetValue = if (isCapturing) 8.dp else 16.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "innerShapeCorner"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "sonar")
    val sonarProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sonarProgress"
    )

    val outerColor by animateColorAsState(
        targetValue = when {
            isFinalizing -> studioColors.successAccent
            isCapturing -> studioColors.wavePrimary
            else -> studioColors.wavePrimary
        },
        label = "outerRingColor"
    )

    Box(
        modifier = modifier
            .size(124.dp)
            .semantics {
                contentDescription = if (isCapturing) "Stop system audio recording" else "Start system audio recording"
            },
        contentAlignment = Alignment.Center
    ) {
        if (isCapturing) {
            // Animated sonar rings
            Box(
                modifier = Modifier
                    .size(86.dp + (36.dp * sonarProgress))
                    .clip(CircleShape)
                    .border(
                        width = 2.dp,
                        color = outerColor.copy(alpha = (1f - sonarProgress) * 0.55f),
                        shape = CircleShape
                    )
            )
            val secondaryProgress = (sonarProgress + 0.5f) % 1f
            Box(
                modifier = Modifier
                    .size(86.dp + (36.dp * secondaryProgress))
                    .clip(CircleShape)
                    .border(
                        width = 1.5.dp,
                        color = studioColors.waveSecondary.copy(alpha = (1f - secondaryProgress) * 0.45f),
                        shape = CircleShape
                    )
            )
        }

        // Outer metallic studio ring
        Box(
            modifier = Modifier
                .scale(buttonScale)
                .size(92.dp)
                .clip(CircleShape)
                .border(
                    width = 3.dp,
                    color = outerColor.copy(alpha = if (isCapturing) 0.9f else 0.45f),
                    shape = CircleShape
                )
                .background(MaterialTheme.colorScheme.surface)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = !isFinalizing,
                    role = Role.Button,
                    onClick = onClick
                )
                .testTag("primary_record_stop_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = if (isCapturing) {
                                listOf(studioColors.wavePrimary, Color(0xFFC81E1E))
                            } else {
                                listOf(studioColors.wavePrimary, studioColors.waveSecondary)
                            }
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(innerSize)
                        .clip(RoundedCornerShape(innerCorner))
                        .background(Color.White)
                )
            }
        }
    }
}
