package com.greglocaltime.glt.ui

import android.content.Context
import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.greglocaltime.glt.map.MapPoint
import com.greglocaltime.glt.ui.theme.Glow
import com.greglocaltime.glt.ui.theme.Horizon
import com.greglocaltime.glt.ui.theme.Ink
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.HeatmapLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.util.Locale

/**
 * The public map: OpenFreeMap's dark vector map with place names in the phone's language, and the
 * points as glow-ringed horizon-orange pins or a heatmap (like map.html). Tapping near a pin
 * reports it; tapping elsewhere reports null.
 */
@Composable
internal fun PointsMap(
    points: List<MapPoint>,
    heatmap: Boolean,
    onPointTapped: (MapPoint?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val touchRadius = 24f * LocalDensity.current.density
    val currentPoints by rememberUpdatedState(points)
    val currentHeatmap by rememberUpdatedState(heatmap)
    val currentOnPointTapped by rememberUpdatedState(onPointTapped)
    val mapView = remember { createMapView(context) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    // Fit the view to the points once, when they first arrive (not on every refresh).
    var fitted by remember { mutableStateOf(false) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            // Leaving the map screen while the app is in the foreground: wind the view down in order.
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { loaded ->
            loaded.configure()
            loaded.addOnMapClickListener { latLng ->
                if (currentHeatmap) return@addOnMapClickListener false
                val tapped = loaded.nearestPoint(latLng, touchRadius, currentPoints)
                currentOnPointTapped(tapped)
                tapped != null
            }
            loaded.setStyle(Style.Builder().fromUri(STYLE_URL)) { loadedStyle ->
                loadedStyle.showNamesIn(Locale.getDefault().language)
                loadedStyle.addPointLayers()
                map = loaded
                style = loadedStyle
            }
        }
    }

    LaunchedEffect(style, points) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(POINTS_SOURCE)?.setGeoJson(points.toFeatures())
        if (points.isNotEmpty() && !fitted) {
            fitted = true
            map?.fitTo(points)
        }
    }

    LaunchedEffect(style, heatmap) {
        val s = style ?: return@LaunchedEffect
        s.getLayer(PINS_LAYER)?.setProperties(PropertyFactory.visibility(if (heatmap) Property.NONE else Property.VISIBLE))
        s.getLayer(HEAT_LAYER)?.setProperties(PropertyFactory.visibility(if (heatmap) Property.VISIBLE else Property.NONE))
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

private fun createMapView(context: Context): MapView {
    MapLibre.getInstance(context)
    val options = MapLibreMapOptions.createFromAttributes(context)
        .foregroundLoadColor(Ink.toArgb())
        .logoEnabled(false)
        // Attribution is shown by the screen itself (OpenStreetMap / OpenMapTiles / OpenFreeMap).
        .attributionEnabled(false)
        .compassEnabled(false)
        .rotateGesturesEnabled(false)
        .tiltGesturesEnabled(false)
        .minZoomPreference(MIN_ZOOM)
        .maxZoomPreference(MAX_ZOOM)
        .camera(CameraPosition.Builder().target(LatLng(20.0, 0.0)).zoom(MIN_ZOOM).build())
    return MapView(context, options).apply {
        setBackgroundColor(Ink.toArgb())
        onCreate(null)
    }
}

private fun MapLibreMap.configure() {
    uiSettings.isLogoEnabled = false
    uiSettings.isAttributionEnabled = false
}

/**
 * OpenFreeMap's labels show the Latin name with the local one under it ("Beijing / 北京").
 * Replaced with the name in the phone's language, else the Latin one, else the local one.
 * Only labels built from place names change; road numbers and the like stay as they are.
 */
private fun Style.showNamesIn(language: String) {
    val name = Expression.coalesce(
        Expression.get("name:$language"),
        Expression.get("name:latin"),
        Expression.get("name"),
    )
    layers.filterIsInstance<SymbolLayer>().forEach { layer ->
        val textField = layer.textField
        if (!textField.isExpression) return@forEach
        val field = textField.expression ?: return@forEach
        if ("name" in field.toString()) layer.setProperties(PropertyFactory.textField(name))
    }
}

/** The points' source and its two layers, pins and heatmap (only one visible at a time). */
private fun Style.addPointLayers() {
    addSource(GeoJsonSource(POINTS_SOURCE, FeatureCollection.fromFeatures(emptyList())))
    addLayer(
        HeatmapLayer(HEAT_LAYER, POINTS_SOURCE).withProperties(
            PropertyFactory.visibility(Property.NONE),
            PropertyFactory.heatmapRadius(28f),
            PropertyFactory.heatmapIntensity(0.6f),
            // Faint for a lone point, building to full glow where points cluster.
            PropertyFactory.heatmapColor(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.heatmapDensity(),
                    Expression.stop(0, Color.Transparent.rgba()),
                    Expression.stop(0.2, Horizon.copy(alpha = 0.3f).rgba()),
                    Expression.stop(0.6, Glow.copy(alpha = 0.6f).rgba()),
                    Expression.stop(1, Glow.copy(alpha = 0.9f).rgba()),
                ),
            ),
        ),
    )
    addLayer(
        CircleLayer(PINS_LAYER, POINTS_SOURCE).withProperties(
            PropertyFactory.circleRadius(6f),
            PropertyFactory.circleColor(Horizon.toArgb()),
            PropertyFactory.circleOpacity(0.85f),
            PropertyFactory.circleStrokeWidth(1.5f),
            PropertyFactory.circleStrokeColor(Glow.toArgb()),
        ),
    )
}

private fun Color.rgba(): Expression =
    Expression.rgba(red * 255f, green * 255f, blue * 255f, alpha)

/** Each point as a feature tagged with its index in [this], so a tap can find it again. */
private fun List<MapPoint>.toFeatures(): FeatureCollection =
    FeatureCollection.fromFeatures(
        mapIndexed { index, p ->
            Feature.fromGeometry(Point.fromLngLat(p.longitude, p.latitude)).apply {
                addNumberProperty(INDEX_PROPERTY, index)
            }
        },
    )

/** The pin closest to a tap, within [radius] pixels, or null. */
private fun MapLibreMap.nearestPoint(tap: LatLng, radius: Float, points: List<MapPoint>): MapPoint? {
    val centre = projection.toScreenLocation(tap)
    val box = RectF(centre.x - radius, centre.y - radius, centre.x + radius, centre.y + radius)
    return queryRenderedFeatures(box, PINS_LAYER)
        .mapNotNull { feature ->
            val point = feature.getNumberProperty(INDEX_PROPERTY)?.toInt()?.let(points::getOrNull)
                ?: return@mapNotNull null
            val screen: PointF = projection.toScreenLocation(LatLng(point.latitude, point.longitude))
            val dx = screen.x - centre.x
            val dy = screen.y - centre.y
            point to dx * dx + dy * dy
        }
        .filter { (_, distance) -> distance <= radius * radius }
        .minByOrNull { (_, distance) -> distance }
        ?.first
}

/** map.html's `fitBounds(bounds.pad(0.3))`, but never closer than a region (one point would fill the screen). */
private fun MapLibreMap.fitTo(points: List<MapPoint>) {
    moveCamera(CameraUpdateFactory.newLatLngBounds(paddedBounds(points), 0))
    if (cameraPosition.zoom > MAX_FIT_ZOOM) moveCamera(CameraUpdateFactory.zoomTo(MAX_FIT_ZOOM))
}

/** The points' bounding box padded by [pad] of its size on each side, clamped to the map's edges. */
internal fun paddedBounds(points: List<MapPoint>, pad: Double = 0.3): LatLngBounds {
    val north = points.maxOf { it.latitude }
    val south = points.minOf { it.latitude }
    val east = points.maxOf { it.longitude }
    val west = points.minOf { it.longitude }
    val latPad = (north - south) * pad
    val lonPad = (east - west) * pad
    return LatLngBounds.from(
        (north + latPad).coerceAtMost(MAX_LATITUDE),
        (east + lonPad).coerceAtMost(180.0),
        (south - latPad).coerceAtLeast(-MAX_LATITUDE),
        (west - lonPad).coerceAtLeast(-180.0),
    )
}

/** OpenFreeMap: free OpenStreetMap vector tiles, no key. */
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
private const val POINTS_SOURCE = "glt-points"
private const val PINS_LAYER = "glt-pins"
private const val HEAT_LAYER = "glt-heat"
private const val INDEX_PROPERTY = "i"
private const val MIN_ZOOM = 0.5
private const val MAX_ZOOM = 18.0
private const val MAX_FIT_ZOOM = 6.0
private const val MAX_LATITUDE = 85.05
