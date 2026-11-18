package com.greglocaltime.glt.wear

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.AmbientTickEffect
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.tooling.preview.devices.WearDevices
import androidx.compose.ui.tooling.preview.Preview
import com.greglocaltime.glt.core.ClockText
import com.greglocaltime.glt.core.dotted
import com.greglocaltime.glt.core.SkyState
import com.greglocaltime.glt.core.formatCoordinates
import com.greglocaltime.glt.core.formatGltTime
import com.greglocaltime.glt.core.formatMinutesOfDay
import com.greglocaltime.glt.core.gltMinutesOfDay
import com.greglocaltime.glt.core.skyState
import com.greglocaltime.glt.wear.data.WearState
import com.greglocaltime.glt.wear.theme.Glow
import com.greglocaltime.glt.wear.theme.GltWearTheme
import com.greglocaltime.glt.wear.theme.Ink
import com.greglocaltime.glt.wear.theme.Paper
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Where the horizon sits on the round screen (lower than the phone's 62 % to leave room above). */
private const val HORIZON_Y = 0.7f

/**
 * GLT over the sky. Interactive: sky, sun, seconds, updated every second. Ambient: black, no sky,
 * no seconds, updated by the system about once a minute (burn-in and battery).
 */
@Composable
fun WearClockScreen(ui: WearUiState) {
    val ambient = LocalAmbientModeManager.current?.currentAmbientMode is AmbientMode.Ambient
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LocalAmbientModeManager.current?.AmbientTickEffect { now = System.currentTimeMillis() }
    if (!ambient) {
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000 - now % 1_000)
            }
        }
    }
    // The phone's choice if it sent one, else the watch's own setting (like the phone's "device").
    val use24Hour = ui.state.use24HourClock ?: DateFormat.is24HourFormat(LocalContext.current)
    ScreenScaffold { WearClockContent(ui, now, use24Hour, ambient) }
}

@Composable
fun WearClockContent(ui: WearUiState, nowMillis: Long, use24Hour: Boolean, ambient: Boolean) {
    val s = ui.state
    val offset = s.offsetMinutes
    Box(Modifier.fillMaxSize()) {
        if (!ambient) {
            // Before the first offset, the sunset sky rather than a guess (as on the phone).
            SkyCanvas(
                skyState(offset?.let { gltMinutesOfDay(nowMillis, it) } ?: s.targetSunsetMinutes.toDouble(), s.targetSunsetMinutes),
                Modifier.fillMaxSize(),
            )
        }
        if (!ui.loaded) return@Box

        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        val shadow = if (ambient) null else Shadow(Ink.copy(alpha = 0.5f), blurRadius = 8f)
        // Content sits above the horizon, centred in the top 70 %.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(HORIZON_Y)
                .padding(horizontal = 28.dp)
                .padding(top = 20.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.eyebrow, formatMinutesOfDay(s.targetSunsetMinutes, use24Hour)).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(shadow = shadow, letterSpacing = 1.5.sp),
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val clock = offset?.let { formatGltTime(nowMillis, displayOffsetMinutes(it, ambient), use24Hour) }
            GltTime(clock, showSeconds = !ambient, shadow = shadow)
            Text(
                text = if (ui.permissionDenied && !s.fromDevice && !s.fromPhone) {
                    dotted(stringResource(R.string.location_off), stringResource(R.string.using_default))
                } else {
                    formatCoordinates(s.latitude, s.longitude)
                },
                style = MaterialTheme.typography.bodyExtraSmall.copy(shadow = shadow),
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (offset != null) {
                Text(
                    text = stringResource(R.string.offset_value, offset / 60),
                    style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                    color = if (ambient) secondary else Glow,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Ambient only redraws on the device's minute tick, but GLT minutes change at UTC + offset, which
 * is usually mid-minute (+11.39 h = +11:23:24, so at :36). With the exact offset the ambient clock
 * would lag up to a minute. Rounding to whole minutes (like the complication's zone) makes GLT
 * change on the tick, within 30 s of exact. Interactive keeps the exact offset (it shows seconds).
 */
internal fun displayOffsetMinutes(offsetMinutes: Double, ambient: Boolean): Double =
    if (ambient) offsetMinutes.roundToInt().toDouble() else offsetMinutes

/**
 * "3:42" big (auto-sized to fit, so it never forces scrolling at large font sizes), with smaller
 * seconds and AM/PM beside it. Ambient drops the seconds.
 */
@Composable
private fun GltTime(clock: ClockText?, showSeconds: Boolean, shadow: Shadow?) {
    val display = MaterialTheme.typography.displayLarge
    val color = MaterialTheme.colorScheme.onBackground
    val hhmm = clock?.time?.substringBeforeLast(':') ?: stringResource(R.string.time_placeholder)
    val seconds = clock?.time?.substringAfterLast(':')
    Row(verticalAlignment = Alignment.Bottom) {
        BasicText(
            text = hhmm,
            style = display.copy(color = color, fontFamily = FontFamily.Monospace, shadow = shadow),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = display.fontSize),
            modifier = Modifier.weight(1f, fill = false),
        )
        // ":43 PM" rather than "43 PM", so the seconds read as part of the time.
        val small = listOfNotNull(seconds?.takeIf { showSeconds }?.let { ":$it" }, clock?.meridiem).joinToString(" ")
        if (small.isNotEmpty()) {
            Text(
                text = small,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, shadow = shadow),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
            )
        }
    }
}

/** The phone's sky on a round screen: gradient, horizon line, glowing sun (same colours, from :core). */
@Composable
private fun SkyCanvas(sky: SkyState, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val top = Color(0xFF000000.toInt() or sky.topRgb)
        val bottom = Color(0xFF000000.toInt() or sky.bottomRgb)
        drawRect(Brush.verticalGradient(listOf(top, bottom)))
        val y = size.height * HORIZON_Y
        drawLine(Paper.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        val center = Offset(size.width * sky.sunX, y)
        val core = 6.dp.toPx()
        val glow = core + 22.dp.toPx()
        drawCircle(
            Brush.radialGradient(
                0f to Glow.copy(alpha = 0.55f),
                1f to Glow.copy(alpha = 0f),
                center = center,
                radius = glow,
            ),
            radius = glow,
            center = center,
            alpha = sky.sunAlpha,
        )
        drawCircle(Glow, radius = core, center = center, alpha = sky.sunAlpha)
    }
}

// 2026-01-01T12:00Z, Baltimore offset -113.28 min: GLT 10:06:43 (day). +9:53:17 = sunset.
private const val PREVIEW_NOON_UTC = 1767268800000L
private val PREVIEW_STATE = WearUiState(
    state = WearState(offsetMinutes = -113.28, offsetUtcEpochDay = 0, fromDevice = true),
    loaded = true,
)

@Preview(device = WearDevices.LARGE_ROUND, name = "Day")
@Composable
private fun DayPreview() = GltWearTheme { WearClockContent(PREVIEW_STATE, PREVIEW_NOON_UTC, false, ambient = false) }

@Preview(device = WearDevices.SMALL_ROUND, name = "Sunset, small")
@Composable
private fun SunsetPreview() =
    GltWearTheme { WearClockContent(PREVIEW_STATE, PREVIEW_NOON_UTC + 35_597_000L, false, ambient = false) }

@Preview(device = WearDevices.LARGE_ROUND, name = "Ambient")
@Composable
private fun AmbientPreview() =
    GltWearTheme { WearClockContent(PREVIEW_STATE, PREVIEW_NOON_UTC + 16 * 3_600_000L, true, ambient = true) }
