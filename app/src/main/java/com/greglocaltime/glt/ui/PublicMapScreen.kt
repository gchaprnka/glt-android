package com.greglocaltime.glt.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.greglocaltime.glt.R
import com.greglocaltime.glt.core.formatCoordinates
import com.greglocaltime.glt.map.FirestoreMapPointLoader
import com.greglocaltime.glt.map.MapPoint
import com.greglocaltime.glt.ui.theme.Ink
import com.greglocaltime.glt.ui.theme.InkRaised
import com.greglocaltime.glt.ui.theme.Paper
import com.greglocaltime.glt.ui.theme.Slate

/** The website's map.html, built in: everyone who shares their location, as pins or a heatmap. */
@Composable
internal fun PublicMapScreen(
    onBack: () -> Unit,
    viewModel: PublicMapViewModel = viewModel { PublicMapViewModel(FirestoreMapPointLoader()) },
) {
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { viewModel.refreshIfStale() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var heatmap by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<MapPoint?>(null) }
    val points = (state as? MapPointsState.Loaded)?.points.orEmpty()

    Box(Modifier.fillMaxSize().background(Ink)) {
        PointsMap(
            points = points,
            heatmap = heatmap,
            onPointTapped = { selected = it },
            modifier = Modifier.fillMaxSize(),
        )

        MapHeader(
            state = state,
            heatmap = heatmap,
            onHeatmap = {
                heatmap = it
                selected = null
            },
            onBack = onBack,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        when (val current = state) {
            MapPointsState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            MapPointsState.Failed -> Column(
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MapMessage(stringResource(R.string.map_error))
                OutlinedButton(onClick = viewModel::retry) { Text(stringResource(R.string.retry)) }
            }
            is MapPointsState.Loaded -> if (current.points.isEmpty()) {
                MapMessage(stringResource(R.string.map_empty), Modifier.align(Alignment.Center).padding(32.dp))
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            selected?.let { point ->
                Surface(shape = RoundedCornerShape(8.dp), color = InkRaised, contentColor = Paper) {
                    Text(
                        text = point.city.ifBlank { formatCoordinates(point.latitude, point.longitude) },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Attribution()
        }
    }
}

/** map.html's header: title and count, with the Pins / Heatmap switch. */
@Composable
private fun MapHeader(
    state: MapPointsState,
    heatmap: Boolean,
    onHeatmap: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Ink.copy(alpha = 0.9f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(end = 16.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.back),
                    tint = Paper,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.map_title), style = MaterialTheme.typography.titleMedium, color = Paper)
                Text(
                    text = when (state) {
                        is MapPointsState.Loaded ->
                            pluralStringResource(R.plurals.map_point_count, state.points.size, state.points.size)
                        else -> stringResource(R.string.map_loading)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate,
                )
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.padding(start = 16.dp, top = 4.dp)) {
            listOf(false to R.string.map_mode_pins, true to R.string.map_mode_heatmap)
                .forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = heatmap == value,
                        onClick = { onHeatmap(value) },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                    ) { Text(stringResource(label)) }
                }
        }
    }
}

@Composable
private fun MapMessage(text: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(8.dp), color = Ink.copy(alpha = 0.85f), contentColor = Paper) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(16.dp),
        )
    }
}

/** The map data's required attribution (OpenFreeMap, OpenMapTiles, OpenStreetMap), linking to OpenStreetMap's copyright page. */
@Composable
private fun Attribution() {
    val uriHandler = LocalUriHandler.current
    Text(
        text = stringResource(R.string.map_attribution),
        style = MaterialTheme.typography.labelSmall,
        color = Paper.copy(alpha = 0.8f),
        modifier = Modifier
            .background(Ink.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
            .clickable(role = Role.Button) { uriHandler.openUri(OSM_COPYRIGHT_URL) }
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

private const val OSM_COPYRIGHT_URL = "https://www.openstreetmap.org/copyright"
