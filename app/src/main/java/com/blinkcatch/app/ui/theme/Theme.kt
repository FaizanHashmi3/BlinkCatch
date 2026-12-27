package com.blinkcatch.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val LanvColorScheme = darkColorScheme(
    primary = BrandBlue,
    onPrimary = OnBrand,
    primaryContainer = BrandBlueContainer,
    onPrimaryContainer = BrandBlueLight,
    secondary = BrandBlueLight,
    onSecondary = OnBrand,
    background = DarkBackground,
    onBackground = TextPrimary,
    surface = DarkSurface,
    onSurface = TextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = DarkSurfaceElevated,
    outline = Outline,
    outlineVariant = Outline,
    error = ErrorRed
)

/** Lanv AI is a dark, brand-blue app on every device (no Material You recolouring). */
@Composable
fun LanvAITheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LanvColorScheme,
        typography = Typography,
        content = content
    )
}
