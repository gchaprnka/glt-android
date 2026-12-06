package com.greglocaltime.glt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.res.painterResource
import com.greglocaltime.glt.core.formatCoordinates
import com.greglocaltime.glt.location.PlaceResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import com.greglocaltime.glt.map.PublicMap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.greglocaltime.glt.R
import com.greglocaltime.glt.core.formatMinutesOfDay
import com.greglocaltime.glt.data.GltSettings

/** The web app's "Location & settings" panel, as a bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheet(
    settings: GltSettings,
    use24Hour: Boolean,
    locationStatus: LocationStatus,
    placeSearch: PlaceSearchState,
    onDismiss: () -> Unit,
    onSearchPlaces: (query: String) -> Unit,
    onChoosePlace: (PlaceResult) -> Unit,
    onManualLocation: (latitude: Double, longitude: Double) -> Unit,
    onUseMyLocation: () -> Unit,
    onTargetSunsetMinutes: (Int) -> Unit,
    onUse24HourClock: (Boolean) -> Unit,
    onShareOnMap: (Boolean) -> Unit,
    onViewMap: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge)

            PlaceSearchField(placeSearch, onSearchPlaces, onChoosePlace)

            Text(stringResource(R.string.coordinates_heading), style = MaterialTheme.typography.labelLarge)
            CoordinatesEditor(settings, onManualLocation)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = onUseMyLocation,
                    enabled = locationStatus != LocationStatus.LOCATING,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.use_my_location)) }
                locationStatus.messageRes()?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodySmall)
                }
            }

            SunsetTargetRow(settings.targetSunsetMinutes, use24Hour, onTargetSunsetMinutes)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.clock_format), style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false to R.string.clock_12_hour, true to R.string.clock_24_hour)
                        .forEachIndexed { index, (value, label) ->
                            SegmentedButton(
                                selected = use24Hour == value,
                                onClick = { onUse24HourClock(value) },
                                shape = SegmentedButtonDefaults.itemShape(index, 2),
                            ) { Text(stringResource(label)) }
                        }
                }
            }

            PublicMapSection(settings.shareOnMap, onShareOnMap, onViewMap)
        }
    }
}

/** Pick a location by name: search, then tap one of the matches. */
@Composable
private fun PlaceSearchField(
    state: PlaceSearchState,
    onSearch: (String) -> Unit,
    onChoose: (PlaceResult) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val search = {
        if (query.isNotBlank()) {
            onSearch(query)
            focusManager.clearFocus()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.place_search_label)) },
            placeholder = { Text(stringResource(R.string.place_search_placeholder)) },
            trailingIcon = {
                IconButton(onClick = search, enabled = query.isNotBlank() && state != PlaceSearchState.Searching) {
                    Icon(
                        painterResource(R.drawable.ic_search),
                        contentDescription = stringResource(R.string.place_search_button),
                    )
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            modifier = Modifier.fillMaxWidth(),
        )

        when (state) {
            PlaceSearchState.Idle -> Unit
            PlaceSearchState.Searching -> LinearProgressIndicator(Modifier.fillMaxWidth())
            PlaceSearchState.Failed -> SearchMessage(stringResource(R.string.place_search_failed))
            is PlaceSearchState.Results ->
                if (state.places.isEmpty()) {
                    SearchMessage(stringResource(R.string.place_search_none, state.query))
                } else {
                    Column {
                        SearchMessage(stringResource(R.string.place_search_pick))
                        state.places.forEach { place ->
                            PlaceRow(place) {
                                query = ""
                                onChoose(place)
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun PlaceRow(place: PlaceResult, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Text(place.name, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = listOfNotNull(place.country, formatCoordinates(place.latitude, place.longitude))
                .joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SearchMessage(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CoordinatesEditor(
    settings: GltSettings,
    onManualLocation: (latitude: Double, longitude: Double) -> Unit,
) {
    // Reset the fields whenever the saved location changes (e.g. a GPS fix arrives).
    val savedLat = formatCoordinateInput(settings.latitude)
    val savedLon = formatCoordinateInput(settings.longitude)
    var latText by rememberSaveable(savedLat) { mutableStateOf(savedLat) }
    var lonText by rememberSaveable(savedLon) { mutableStateOf(savedLon) }
    val lat = parseLatitude(latText)
    val lon = parseLongitude(lonText)
    val changed = latText != savedLat || lonText != savedLon
    val canApply = lat != null && lon != null && changed
    val focusManager = LocalFocusManager.current
    val apply = {
        if (lat != null && lon != null) {
            onManualLocation(lat, lon)
            focusManager.clearFocus()
        }
    }
    val numberKeyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = latText,
            onValueChange = { latText = it },
            label = { Text(stringResource(R.string.latitude)) },
            isError = lat == null,
            supportingText = if (lat == null) {
                { Text(stringResource(R.string.latitude_error)) }
            } else null,
            singleLine = true,
            keyboardOptions = numberKeyboard,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = lonText,
            onValueChange = { lonText = it },
            label = { Text(stringResource(R.string.longitude)) },
            isError = lon == null,
            supportingText = if (lon == null) {
                { Text(stringResource(R.string.longitude_error)) }
            } else null,
            singleLine = true,
            keyboardOptions = numberKeyboard.copy(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canApply) apply() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = apply, enabled = canApply, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.apply_coordinates))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SunsetTargetRow(
    targetMinutes: Int,
    use24Hour: Boolean,
    onTargetSunsetMinutes: (Int) -> Unit,
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.sunset_target), style = MaterialTheme.typography.labelLarge)
        FilledTonalButton(onClick = { showPicker = true }) {
            Text(formatMinutesOfDay(targetMinutes, use24Hour))
        }
    }
    if (showPicker) {
        MinutesPickerDialog(
            title = stringResource(R.string.sunset_target),
            initialMinutes = targetMinutes,
            use24Hour = use24Hour,
            onPicked = onTargetSunsetMinutes,
            onDismiss = { showPicker = false },
        )
    }
}

/** A time picker dialog in minutes after midnight (the sunset target, the alarm). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MinutesPickerDialog(
    title: String,
    initialMinutes: Int,
    use24Hour: Boolean,
    onPicked: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val pickerState = rememberTimePickerState(
        initialHour = initialMinutes / 60,
        initialMinute = initialMinutes % 60,
        is24Hour = use24Hour,
    )
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onPicked(pickerState.hour * 60 + pickerState.minute)
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    ) {
        TimePicker(state = pickerState)
    }
}

/** Opt-in map sharing (off by default), plus links to the map and the privacy policy. */
@Composable
private fun PublicMapSection(shareOnMap: Boolean, onShareOnMap: (Boolean) -> Unit, onViewMap: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 12.dp))
        Text(stringResource(R.string.public_map), style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = shareOnMap, role = Role.Switch, onValueChange = onShareOnMap),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.share_on_map),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = shareOnMap, onCheckedChange = null)
        }
        Text(
            stringResource(R.string.share_on_map_details),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onViewMap) {
                Text(stringResource(R.string.view_public_map))
            }
            TextButton(onClick = { uriHandler.openUri(PublicMap.PRIVACY_URL) }) {
                Text(stringResource(R.string.privacy_policy))
            }
        }
    }
}

internal fun LocationStatus.messageRes(): Int? = when (this) {
    LocationStatus.IDLE -> null
    LocationStatus.LOCATING -> R.string.location_status_locating
    LocationStatus.UPDATED -> R.string.location_status_updated
    LocationStatus.UNAVAILABLE -> R.string.location_status_unavailable
    LocationStatus.PERMISSION_DENIED -> R.string.location_status_denied
}
