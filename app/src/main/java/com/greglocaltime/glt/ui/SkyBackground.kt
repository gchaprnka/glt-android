package com.greglocaltime.glt.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.greglocaltime.glt.core.SkyState
import com.greglocaltime.glt.ui.theme.Glow
import com.greglocaltime.glt.ui.theme.Paper

/** Vertical position of the horizon line and the sun, as a fraction of the height (web: `top:62%`; lower here, with the clock just above it). */
internal const val HORIZON_Y = 0.66f

/**
 * The web app's `#sky`: a two-colour gradient, a faint horizon line, and a glowing sun dot that
 * moves left→right across the day. Same transitions as the CSS: 2 s for colours, 1 s for the sun.
 */
@Composable
fun SkyBackground(sky: SkyState, modifier: Modifier = Modifier) {
    val linear2s = tween<Color>(2_000, easing = LinearEasing)
    val linear1s = tween<Float>(1_000, easing = LinearEasing)
    val top by animateColorAsState(Color(0xFF000000.toInt() or sky.topRgb), linear2s, label = "skyTop")
    val bottom by animateColorAsState(Color(0xFF000000.toInt() or sky.bottomRgb), linear2s, label = "skyBottom")
    val sunX by animateFloatAsState(sky.sunX, linear1s, label = "sunX")
    val sunAlpha by animateFloatAsState(sky.sunAlpha, linear1s, label = "sunAlpha")

    Canvas(modifier) {
        drawRect(Brush.verticalGradient(listOf(top, bottom)))

        val horizonY = size.height * HORIZON_Y
        drawLine(
            color = Paper.copy(alpha = 0.35f),
            start = Offset(0f, horizonY),
            end = Offset(size.width, horizonY),
            strokeWidth = 1.dp.toPx(),
        )

        // CSS: 14px dot + box-shadow 0 0 24px 6px rgba(244,184,96,0.55).
        val center = Offset(size.width * sunX, horizonY)
        val core = 7.dp.toPx()
        val glowRadius = core + 6.dp.toPx() + 24.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                0f to Glow.copy(alpha = 0.55f),
                (core + 6.dp.toPx()) / glowRadius to Glow.copy(alpha = 0.4f),
                1f to Glow.copy(alpha = 0f),
                center = center,
                radius = glowRadius,
            ),
            radius = glowRadius,
            center = center,
            alpha = sunAlpha,
        )
        drawCircle(Glow, radius = core, center = center, alpha = sunAlpha)
    }
}
