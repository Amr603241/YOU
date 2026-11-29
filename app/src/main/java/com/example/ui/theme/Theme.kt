package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val SafiDarkColorScheme = darkColorScheme(
    primary = CrimsonPrimary,
    onPrimary = Color.White,
    primaryContainer = CrimsonContainer,
    onPrimaryContainer = CrimsonGlow,
    secondary = AmberSecondary,
    onSecondary = Color(0xFF1E1300),
    secondaryContainer = AmberContainer,
    onSecondaryContainer = AmberSecondary,
    tertiary = SkyTertiary,
    onTertiary = Color(0xFF002438),
    tertiaryContainer = SkyContainer,
    onTertiaryContainer = SkyTertiary,
    background = ObsidianBackground,
    onBackground = PureText,
    surface = ObsidianSurface,
    onSurface = PureText,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianElevated,
    outline = SubtleOutline,
    outlineVariant = Color(0xFF202432),
    error = ErrorRed,
    onError = Color.White,
)

val SafiShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SafiPlayTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SafiDarkColorScheme,
        typography = AppTypography,
        shapes = SafiShapes,
        content = content,
    )
}
