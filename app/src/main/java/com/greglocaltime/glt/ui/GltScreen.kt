package com.greglocaltime.glt.ui

import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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

/** Minimal GLT screen: wires location, offset and settings. The full clock UI comes later. */
@Composable
fun GltScreen(
    modifier: Modifier = Modifier,
    viewModel: GltViewModel = viewModel(factory = GltViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val use24Hour = state.settings.use24HourClock ?: DateFormat.is24HourFormat(LocalContext.current)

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

    GltContent(
        state = state,
        use24Hour = use24Hour,
        onOpenSettings = { showSettings = true },
        modifier = modifier,
    )

    if (showSettings) {
        SettingsSheet(
            settings = state.settings,
            use24Hour = use24Hour,
            locationStatus = state.locationStatus,
            onDismiss = { showSettings = false },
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
        )
    }
}

@Composable
private fun GltContent(
    state: GltUiState,
    use24Hour: Boolean,
    onOpenSettings: () -> Unit,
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

    Box(modifier = modifier.fillMaxSize()) {
        IconButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings_open))
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(
                    R.string.glt_headline,
                    formatMinutesOfDay(settings.targetSunsetMinutes, use24Hour),
                ),
                style = MaterialTheme.typography.labelLarge,
            )
            val clock = offset?.let { formatGltTime(nowMillis, it, use24Hour) }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = clock?.time ?: stringResource(R.string.glt_time_placeholder),
                    style = MaterialTheme.typography.displayLarge,
                    fontFamily = FontFamily.Monospace,
                )
                clock?.meridiem?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                    )
                }
            }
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
            state.locationStatus.messageRes()?.let {
                Text(stringResource(it), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun LocationSource.labelRes(): Int = when (this) {
    LocationSource.DEFAULT -> R.string.location_source_default
    LocationSource.GPS -> R.string.location_source_gps
    LocationSource.MANUAL -> R.string.location_source_manual
}

@Preview(showBackground = true)
@Composable
private fun GltContentPreview() {
    GregLocalTimeTheme {
        GltContent(
            state = GltUiState(settings = GltSettings(offsetMinutes = -113.28, offsetUtcEpochDay = 0)),
            use24Hour = false,
            onOpenSettings = {},
        )
    }
}
