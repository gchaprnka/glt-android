package com.greglocaltime.glt.ui

import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.clickable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greglocaltime.glt.R
import com.greglocaltime.glt.core.ClockText
import com.greglocaltime.glt.core.dotted
import com.greglocaltime.glt.core.formatCoordinates
import com.greglocaltime.glt.core.formatGltTime
import com.greglocaltime.glt.core.formatMinutesOfDay
import com.greglocaltime.glt.core.formatZoneTime
import com.greglocaltime.glt.core.gltMinutesOfDay
import com.greglocaltime.glt.core.skyState
import com.greglocaltime.glt.core.zoneLabel
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.data.LocationSource
import com.greglocaltime.glt.ui.theme.Glow
import com.greglocaltime.glt.ui.theme.GregLocalTimeTheme
import com.greglocaltime.glt.ui.theme.Ink
import com.greglocaltime.glt.ui.theme.Paper
import kotlinx.coroutines.delay
import java.time.ZoneId

/** The GLT clock over the sky, plus the settings sheet. Layout follows the web app's `#wrap`. */
@Composable
fun GltScreen(
    modifier: Modifier = Modifier,
    viewModel: GltViewModel = viewModel(factory = GltViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val use24Hour = state.settings.use24HourClock ?: DateFormat.is24HourFormat(LocalContext.current)
    val nowMillis by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000 - value % 1_000)
        }
    }

    var permissionRequestUserInitiated by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> viewModel.onPermissionResult(granted, permissionRequestUserInitiated) }

    // Like the web app: try location automatically once per launch (not on every rotation).
    var autoLocateDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (autoLocateDone) return@LaunchedEffect
        autoLocateDone = true
        if (viewModel.hasLocationPermission()) {
            viewModel.refreshLocation(userInitiated = false)
        } else {
            permissionRequestUserInitiated = false
            permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }

    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showMap by rememberSaveable { mutableStateOf(false) }

    if (showMap) {
        PublicMapScreen(onBack = { showMap = false })
        return
    }

    GltContent(
        state = state,
        nowMillis = nowMillis,
        zone = ZoneId.systemDefault(),
        use24Hour = use24Hour,
        onOpenSettings = { showSettings = true },
        onOpenMap = { showMap = true },
        modifier = modifier,
        alarmBar = {
            AlarmBar(
                settings = state.settings,
                use24Hour = use24Hour,
                nowMillis = nowMillis,
                zone = ZoneId.systemDefault(),
                onSetAlarm = viewModel::setAlarm,
                onAlarmEnabled = viewModel::setAlarmEnabled,
                onPermissionsChanged = viewModel::rescheduleAlarm,
            )
        },
    )

    if (showSettings) {
        SettingsSheet(
            settings = state.settings,
            use24Hour = use24Hour,
            locationStatus = state.locationStatus,
            placeSearch = state.placeSearch,
            onDismiss = {
                showSettings = false
                viewModel.clearPlaceSearch()
            },
            onSearchPlaces = viewModel::searchPlaces,
            onChoosePlace = viewModel::choosePlace,
            onManualLocation = viewModel::setManualLocation,
            onUseMyLocation = {
                if (viewModel.hasLocationPermission()) {
                    viewModel.refreshLocation(userInitiated = true)
                } else {
                    permissionRequestUserInitiated = true
                    permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            },
            onTargetSunsetMinutes = viewModel::setTargetSunsetMinutes,
            onUse24HourClock = viewModel::setUse24HourClock,
            onShareOnMap = viewModel::setShareOnMap,
            onViewMap = {
                showSettings = false
                viewModel.clearPlaceSearch()
                showMap = true
            },
        )
    }
}

/**
 * Base style for text on the sky. Deviation from the web app: secondary text is translucent paper
 * rather than slate, and everything gets a soft ink shadow. Slate on the light daytime sky
 * (e.g. rgb(100,140,170)) is nearly invisible.
 */
internal val SkyText = TextStyle(
    fontFamily = FontFamily.Monospace,
    color = Paper,
    shadow = Shadow(color = Ink.copy(alpha = 0.45f), blurRadius = 10f),
)
internal val Muted = Paper.copy(alpha = 0.75f)

/** CSS `.eyebrow` / `.label`: small uppercase monospace with wide tracking. */
internal fun capsStyle(size: TextUnit, tracking: Float) =
    SkyText.copy(fontSize = size, letterSpacing = tracking.em, color = Muted)

@Composable
private fun GltContent(
    state: GltUiState,
    nowMillis: Long,
    zone: ZoneId,
    use24Hour: Boolean,
    onOpenSettings: () -> Unit,
    onOpenMap: () -> Unit,
    modifier: Modifier = Modifier,
    /** The alarm, placed near the bottom above the map button (or after the readings, on short screens). */
    alarmBar: @Composable () -> Unit = {},
) {
    val settings = state.settings
    val offset = state.offsetMinutes
    // Before the first offset is known, show the sky at sunset rather than a guess.
    val sky = skyState(
        gltMinutesNow = offset?.let { gltMinutesOfDay(nowMillis, it) } ?: settings.targetSunsetMinutes.toDouble(),
        targetMinutes = settings.targetSunsetMinutes,
    )

    Box(modifier.fillMaxSize()) {
        SkyBackground(sky, Modifier.fillMaxSize())
        // Until the saved settings load, show only the sky: the defaults would flash the wrong place/format.
        if (!state.loaded) return@Box

        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Nearly the full width (the web app's clamp(3.2rem, 13vw, 8rem), a little larger). Sized off the
            // width only (not the font scale) so it always fits; capped by height for landscape phones.
            val clockSize = with(LocalDensity.current) {
                (maxWidth * 0.15f).coerceIn(51.dp, 128.dp).coerceAtMost(maxHeight * 0.2f).toSp()
            }
            // The content sits just above the horizon so the line and sun stay clear of it;
            // on short screens it scrolls past the horizon instead.
            val topInset = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
            val aboveHorizon = maxHeight * HORIZON_Y - topInset
            // Short screens (landscape phones) have no room below the horizon: the buttons scroll with the rest.
            val buttonsInColumn = maxHeight < 560.dp
            val buttons = @Composable { modifier: Modifier ->
                Column(
                    modifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    alarmBar()
                    MapButton(onOpenMap)
                }
            }
            Column(
                // Not fillMaxSize: its min height would pass through verticalScroll and override heightIn.
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .safeDrawingPadding()
                    .heightIn(min = aboveHorizon)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(
                        R.string.glt_headline,
                        formatMinutesOfDay(settings.targetSunsetMinutes, use24Hour),
                    ).uppercase(),
                    style = capsStyle(11.5.sp, 0.16f),
                )
                ClockReading(
                    clock = offset?.let { formatGltTime(nowMillis, it, use24Hour) },
                    timeStyle = SkyText.copy(
                        fontSize = clockSize,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.02).em,
                    ),
                    meridiemScale = 0.32f,
                    modifier = Modifier.padding(vertical = 3.dp),
                )
                Text(
                    dotted(stringResource(R.string.brand_name), stringResource(R.string.label_right_now)),
                    style = SkyText.copy(fontSize = 15.sp, color = Muted),
                )
                LocationLine(settings)

                FlowRow(
                    modifier = Modifier.padding(top = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SubClock(formatGltTime(nowMillis, 0.0, use24Hour), stringResource(R.string.utc_label))
                    SubClock(formatZoneTime(nowMillis, zone, use24Hour), zoneLabel(zone))
                    SubReading(
                        text = offset?.let { stringResource(R.string.glt_offset_value, it / 60) }
                            ?: stringResource(R.string.offset_placeholder),
                        label = stringResource(R.string.glt_offset_label),
                    )
                }
                if (buttonsInColumn) buttons(Modifier.padding(top = 20.dp))
            }
            if (!buttonsInColumn) {
                buttons(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .safeDrawingPadding()
                        .padding(bottom = 24.dp),
                )
            }

            GearButton(onOpenSettings, Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp))
        }
    }
}

/** A time with an optional, smaller, muted AM/PM (CSS `.meridiem`). */
@Composable
private fun ClockReading(
    clock: ClockText?,
    timeStyle: TextStyle,
    meridiemScale: Float,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            text = clock?.time ?: stringResource(R.string.glt_time_placeholder),
            style = timeStyle,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.alignByBaseline(),
        )
        clock?.meridiem?.let {
            Text(
                text = it,
                style = timeStyle.copy(
                    fontSize = timeStyle.fontSize * meridiemScale,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.em,
                    color = Muted,
                ),
                modifier = Modifier.alignByBaseline().padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun SubClock(clock: ClockText, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ClockReading(
            clock = clock,
            timeStyle = SkyText.copy(fontSize = 20.sp),
            meridiemScale = 0.55f,
        )
        Text(label.uppercase(), style = capsStyle(11.sp, 0.15f))
    }
}

@Composable
private fun SubReading(text: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text, style = SkyText.copy(fontSize = 20.sp))
        Text(label.uppercase(), style = capsStyle(11.sp, 0.15f))
    }
}

/**
 * "Default location · 39.29°N, 76.61°W" in glow, after an icon for where it came from: a slashed arrow
 * for the default, an arrow for GPS, a pin for a place picked by hand. A known place name replaces the label.
 */
@Composable
private fun LocationLine(settings: GltSettings) {
    val (icon, fallback) = when (settings.locationSource) {
        LocationSource.DEFAULT -> R.drawable.ic_location_off to R.string.location_default
        LocationSource.GPS -> R.drawable.ic_location_gps to R.string.location_current
        LocationSource.MANUAL -> R.drawable.ic_location_pin to R.string.location_chosen
    }
    val name = settings.placeName.takeIf { settings.locationSource != LocationSource.DEFAULT }
        ?: stringResource(fallback)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Glow, modifier = Modifier.size(15.dp))
        Text(
            text = dotted(name, formatCoordinates(settings.latitude, settings.longitude)),
            style = SkyText.copy(
                fontSize = 13.sp,
                letterSpacing = 0.02.em,
                color = Glow,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

/** A translucent ink pill on the sky: the alarm and the map button. */
@Composable
internal fun SkyPill(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(percent = 50)
    Surface(
        shape = shape,
        color = Ink.copy(alpha = 0.35f),
        contentColor = Paper,
        modifier = if (onClick == null) modifier else modifier.clip(shape).clickable(role = Role.Button, onClick = onClick),
        content = content,
    )
}

/** Opens the built-in public map. */
@Composable
private fun MapButton(onClick: () -> Unit) {
    SkyPill(onClick = onClick) {
        Row(
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(painterResource(R.drawable.ic_map), contentDescription = null, modifier = Modifier.size(22.dp))
            Text(stringResource(R.string.map_button), style = SkyText.copy(fontSize = 17.sp, letterSpacing = 0.04.em))
        }
    }
}

/** A 40dp translucent ink circle, inside a 48dp touch target. */
@Composable
private fun GearButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = Ink.copy(alpha = 0.45f),
            contentColor = Paper,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.settings_open),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

// 2026-01-01T12:00Z; Baltimore offset -113.28 min → GLT 10:06:43. Sunset = +9:53:17, night = +16 h (02:06).
private const val PREVIEW_NOON_UTC = 1767268800000L

@Composable
private fun PreviewAt(nowMillis: Long, offsetMinutes: Double, use24Hour: Boolean) {
    GregLocalTimeTheme {
        GltContent(
            state = GltUiState(
                settings = GltSettings(offsetMinutes = offsetMinutes, offsetUtcEpochDay = 0),
                loaded = true,
            ),
            nowMillis = nowMillis,
            zone = ZoneId.of("America/New_York"),
            use24Hour = use24Hour,
            onOpenSettings = {},
            onOpenMap = {},
            alarmBar = {
                AlarmBar(
                    settings = GltSettings(),
                    use24Hour = use24Hour,
                    nowMillis = nowMillis,
                    zone = ZoneId.of("America/New_York"),
                    onSetAlarm = {},
                    onAlarmEnabled = {},
                    onPermissionsChanged = {},
                )
            },
        )
    }
}

@Preview(name = "Day", device = "id:pixel_8")
@Composable
private fun DayPreview() = PreviewAt(PREVIEW_NOON_UTC, -113.28, use24Hour = false)

@Preview(name = "Sunset", device = "id:pixel_8")
@Composable
private fun SunsetPreview() = PreviewAt(PREVIEW_NOON_UTC + 35_597_000L, -113.28, use24Hour = false)

@Preview(name = "Night, 24 h", device = "id:pixel_8")
@Composable
private fun NightPreview() = PreviewAt(PREVIEW_NOON_UTC + 16 * 3_600_000L, -113.28, use24Hour = true)
