package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = PlatinumSilver,
    onPrimary = OnPlatinum,
    primaryContainer = PlatinumContainer,
    onPrimaryContainer = PlatinumSilver,
    secondary = SteelGrey,
    onSecondary = Color(0xFF0D0E12),
    secondaryContainer = SteelContainer,
    onSecondaryContainer = PlatinumSilver,
    tertiary = StatusEmerald,
    onTertiary = Color(0xFF052012),
    tertiaryContainer = StatusEmeraldContainer,
    onTertiaryContainer = StatusEmerald,
    background = CarbonBlack,
    onBackground = TextOnDark,
    surface = ObsidianSurface,
    onSurface = TextOnDark,
    surfaceVariant = GraphiteSurface,
    onSurfaceVariant = TextOnDarkMuted,
    surfaceContainerLowest = CarbonBlack,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = GraphiteSurface,
    surfaceContainerHigh = TitaniumSurface,
    surfaceContainerHighest = TitaniumSurfaceHigh,
    outline = GunmetalOutline,
    outlineVariant = GunmetalOutlineSoft,
    error = StatusRose,
    onError = Color(0xFF2B0709),
    errorContainer = StatusRoseContainer,
    onErrorContainer = StatusRose
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF181A1F),
    onPrimary = Color.White,
    primaryContainer = LightSilverContainer,
    onPrimaryContainer = Color(0xFF090A0D),
    secondary = Color(0xFF525866),
    onSecondary = Color.White,
    secondaryContainer = LightSteelContainer,
    onSecondaryContainer = Color(0xFF181A1F),
    tertiary = Color(0xFF15803D),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCFCE7),
    onTertiaryContainer = Color(0xFF14532D),
    background = FrostBg,
    onBackground = TextOnLight,
    surface = FrostSurface,
    onSurface = TextOnLight,
    surfaceVariant = FrostSurfaceHigh,
    onSurfaceVariant = TextOnLightMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = FrostSurface,
    surfaceContainer = FrostSurfaceHigh,
    surfaceContainerHigh = FrostSurfaceHighest,
    surfaceContainerHighest = Color(0xFFC5CAD3),
    outline = FrostOutline,
    outlineVariant = Color(0xFFE5E7EB),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val FloatDockShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FloatDockTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = FloatDockTypography,
        shapes = FloatDockShapes,
        content = content
    )
}
