package com.greglocaltime.glt.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greglocaltime.glt.R
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.data.LocationSource
import com.greglocaltime.glt.ui.theme.GregLocalTimeTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Minimal GLT screen: wires location + offset. The full clock UI comes later. */
@Composable
fun GltScreen(
    modifier: Modifier = Modifier,
    viewModel: GltViewModel = viewModel(factory = GltViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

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

    GltContent(
        state = state,
        onUseMyLocation = {
            if (viewModel.hasLocationPermission()) {
                viewModel.refreshLocation(userInitiated = true)
            } else {
                permissionRequestUserInitiated = true
                permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun GltContent(
    state: GltUiState,
    onUseMyLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nowMillis by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000 - value % 1_000)
        }
    }
    val settings = state.settings
    val offset = state.offsetMinutes

    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.glt_headline, formatMinutesOfDay(settings.targetSunsetMinutes)),
            style = MaterialTheme.typography.labelLarge,
        )
        Text(
            text = offset?.let { formatGltTime(nowMillis, it) }
                ?: stringResource(R.string.glt_time_placeholder),
            style = MaterialTheme.typography.displayLarge,
            fontFamily = FontFamily.Monospace,
        )
        if (offset != null) {
            Text(
                text = stringResource(R.string.glt_offset_label) + "  " +
                    stringResource(R.string.glt_offset_value, offset / 60),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            text = stringResource(
                R.string.location_line,
                formatCoordinates(settings.latitude, settings.longitude),
                stringResource(settings.locationSource.labelRes()),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = onUseMyLocation,
            enabled = state.locationStatus != LocationStatus.LOCATING,
        ) { Text(stringResource(R.string.use_my_location)) }
        state.locationStatus.messageRes()?.let {
            Text(stringResource(it), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private val GLT_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)

/** GLT wall-clock time: UTC shifted by the offset (same as the web app). */
internal fun formatGltTime(nowMillis: Long, offsetMinutes: Double): String =
    Instant.ofEpochMilli(nowMillis + (offsetMinutes * 60_000).toLong())
        .atOffset(ZoneOffset.UTC)
        .format(GLT_TIME_FORMAT)

private fun formatMinutesOfDay(minutes: Int): String =
    String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)

private fun formatCoordinates(lat: Double, lon: Double): String =
    String.format(
        Locale.ROOT, "%.2f°%s, %.2f°%s",
        abs(lat), if (lat >= 0) "N" else "S",
        abs(lon), if (lon >= 0) "E" else "W",
    )

private fun LocationSource.labelRes(): Int = when (this) {
    LocationSource.DEFAULT -> R.string.location_source_default
    LocationSource.GPS -> R.string.location_source_gps
    LocationSource.MANUAL -> R.string.location_source_manual
}

private fun LocationStatus.messageRes(): Int? = when (this) {
    LocationStatus.IDLE -> null
    LocationStatus.LOCATING -> R.string.location_status_locating
    LocationStatus.UPDATED -> R.string.location_status_updated
    LocationStatus.UNAVAILABLE -> R.string.location_status_unavailable
    LocationStatus.PERMISSION_DENIED -> R.string.location_status_denied
}

@Preview(showBackground = true)
@Composable
private fun GltContentPreview() {
    GregLocalTimeTheme {
        GltContent(
            state = GltUiState(settings = GltSettings(offsetMinutes = -113.28, offsetUtcEpochDay = 0)),
            onUseMyLocation = {},
        )
    }
}
