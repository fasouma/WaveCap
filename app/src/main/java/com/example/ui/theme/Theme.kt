package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.ThemeMode

@Immutable
data class WaveCapStudioColors(
    val wavePrimary: Color,
    val waveSecondary: Color,
    val successAccent: Color,
    val surfaceElevated: Color,
    val subtleBorder: Color,
    val isDark: Boolean
)

val LocalStudioColors = staticCompositionLocalOf {
    WaveCapStudioColors(
        wavePrimary = WaveCoral,
        waveSecondary = WaveAmber,
        successAccent = WaveMint,
        surfaceElevated = DarkSurfaceElevated,
        subtleBorder = DarkOutline,
        isDark = true
    )
}

private val StudioDarkColorScheme = darkColorScheme(
    primary = WaveCoral,
    onPrimary = Color(0xFF1A0403),
    primaryContainer = Color(0xFF3E1514),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = WaveAmber,
    onSecondary = Color(0xFF231600),
    secondaryContainer = Color(0xFF3A280A),
    onSecondaryContainer = Color(0xFFFFE0B2),
    tertiary = WaveMint,
    onTertiary = Color(0xFF002418),
    tertiaryContainer = Color(0xFF0C3628),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkOnSurfaceMuted,
    surfaceContainerLowest = Color(0xFF080A0F),
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceElevated,
    surfaceContainerHigh = DarkSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2B364B),
    outline = DarkOutline,
    outlineVariant = Color(0xFF21293A),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0000)
)

private val StudioLightColorScheme = lightColorScheme(
    primary = WaveCoralDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5E2),
    onPrimaryContainer = Color(0xFF5D110C),
    secondary = WaveAmberDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF0D6),
    onSecondaryContainer = Color(0xFF4D2B00),
    tertiary = WaveMintDeep,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF044731),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightOnSurfaceMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceElevated,
    surfaceContainerHigh = LightSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD7DFEE),
    outline = LightOutline,
    outlineVariant = Color(0xFFE5EAF3),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val WaveCapShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun WaveCapTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = if (isDark) StudioDarkColorScheme else StudioLightColorScheme
    val studioColors = if (isDark) {
        WaveCapStudioColors(
            wavePrimary = WaveCoral,
            waveSecondary = WaveAmber,
            successAccent = WaveMint,
            surfaceElevated = DarkSurfaceElevated,
            subtleBorder = DarkOutline,
            isDark = true
        )
    } else {
        WaveCapStudioColors(
            wavePrimary = WaveCoralDeep,
            waveSecondary = WaveAmberDeep,
            successAccent = WaveMintDeep,
            surfaceElevated = LightSurfaceElevated,
            subtleBorder = LightOutline,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalStudioColors provides studioColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = WaveCapTypography,
            shapes = WaveCapShapes,
            content = content
        )
    }
}
