package com.greglocaltime.glt.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/**
 * Always dark: the app sits on the sky gradient, like the web app, whose panel is an
 * ink-coloured overlay with horizon-orange buttons. No dynamic colour, so it looks the same everywhere.
 */
private val GltColorScheme = darkColorScheme(
    primary = Horizon,
    onPrimary = Ink,
    primaryContainer = Dusk,
    onPrimaryContainer = Paper,
    secondary = Glow,
    onSecondary = Ink,
    secondaryContainer = Dusk,
    onSecondaryContainer = Paper,
    tertiary = Glow,
    onTertiary = Ink,
    background = Ink,
    onBackground = Paper,
    surface = Ink,
    onSurface = Paper,
    onSurfaceVariant = Slate,
    surfaceContainerLowest = Ink,
    surfaceContainerLow = InkRaised,
    surfaceContainer = InkRaised,
    surfaceContainerHigh = InkHigh,
    surfaceContainerHighest = InkHigh,
    outline = Slate,
    outlineVariant = InkOutline,
)

@Composable
fun GregLocalTimeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = GltColorScheme, typography = Typography, content = content)
}
