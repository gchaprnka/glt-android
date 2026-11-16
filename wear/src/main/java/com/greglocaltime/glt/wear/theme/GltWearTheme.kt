package com.greglocaltime.glt.wear.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

// The web app's palette, as in the phone app.
val Ink = Color(0xFF12182B)
val Dusk = Color(0xFF4A3B6B)
val Horizon = Color(0xFFE8734A)
val Glow = Color(0xFFF4B860)
val Paper = Color(0xFFFBF4E8)
val Slate = Color(0xFF8B93AA)

/** Text over the sky: paper, and a muted paper for secondary lines (slate vanishes on the day sky). */
private val GltWearColors = ColorScheme(
    primary = Horizon,
    onPrimary = Ink,
    primaryContainer = Dusk,
    onPrimaryContainer = Paper,
    secondary = Glow,
    onSecondary = Ink,
    background = Color.Black,
    onBackground = Paper,
    onSurface = Paper,
    onSurfaceVariant = Paper.copy(alpha = 0.75f),
    outline = Slate,
)

@Composable
fun GltWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = GltWearColors, content = content)
}
