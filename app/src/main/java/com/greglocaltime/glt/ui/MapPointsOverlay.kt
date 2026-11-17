package com.greglocaltime.glt.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.MotionEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withTranslation
import com.greglocaltime.glt.map.MapPoint
import com.greglocaltime.glt.ui.theme.Glow
import com.greglocaltime.glt.ui.theme.Horizon
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/**
 * The public map's points, drawn like map.html: glow-ringed horizon-orange pins, or a heatmap
 * (soft overlapping glows, brighter where points cluster). One overlay instead of a marker per
 * point keeps thousands of points cheap. Tapping near a pin reports it; tapping elsewhere reports null.
 */
internal class MapPointsOverlay(
    density: Float,
    private val onPointTapped: (MapPoint?) -> Unit,
) : Overlay() {

    var points: List<MapPoint> = emptyList()
        set(value) {
            field = value
            geoPoints = value.map { GeoPoint(it.latitude, it.longitude) }
        }
    var heatmap: Boolean = false

    private var geoPoints: List<GeoPoint> = emptyList()
    private val pixel = Point()

    private val pinRadius = 6f * density
    private val heatRadius = 28f * density
    private val touchRadius = 24f * density

    private val pinFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Horizon.copy(alpha = 0.85f).toArgb()
    }
    private val pinStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Glow.toArgb()
    }
    private val heatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            0f, 0f, heatRadius,
            intArrayOf(
                // Faint per point, so only clusters build up to full glow.
                Glow.copy(alpha = 0.25f).toArgb(),
                Horizon.copy(alpha = 0.1f).toArgb(),
                Color.Transparent.toArgb(),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow || geoPoints.isEmpty()) return
        val projection = mapView.projection
        val margin = if (heatmap) heatRadius else pinRadius * 2
        val right = mapView.width + margin
        val bottom = mapView.height + margin
        for (geoPoint in geoPoints) {
            projection.toPixels(geoPoint, pixel)
            val x = pixel.x.toFloat()
            val y = pixel.y.toFloat()
            if (x < -margin || y < -margin || x > right || y > bottom) continue
            if (heatmap) {
                // The gradient is centred on (0, 0), so move the canvas rather than the circle.
                canvas.withTranslation(x, y) { drawCircle(0f, 0f, heatRadius, heatPaint) }
            } else {
                canvas.drawCircle(x, y, pinRadius, pinFill)
                canvas.drawCircle(x, y, pinRadius, pinStroke)
            }
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        if (heatmap) return false
        val projection = mapView.projection
        var nearest: MapPoint? = null
        var nearestDistance = touchRadius * touchRadius
        geoPoints.forEachIndexed { index, geoPoint ->
            projection.toPixels(geoPoint, pixel)
            val dx = pixel.x - e.x
            val dy = pixel.y - e.y
            val distance = dx * dx + dy * dy
            if (distance <= nearestDistance) {
                nearest = points[index]
                nearestDistance = distance
            }
        }
        onPointTapped(nearest)
        return nearest != null
    }
}

/**
 * map.html's dark tiles, CSS `invert(1) hue-rotate(180deg) brightness(0.85) contrast(0.9) saturate(0.6)`,
 * as one 4×5 colour matrix (for ColorMatrixColorFilter). CSS clamps between steps and this doesn't;
 * the difference isn't visible on map tiles.
 */
internal fun darkTilesColorMatrix(): FloatArray {
    val invert = floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f,
    )
    // CSS hue-rotate(180deg): cos = -1, sin = 0.
    val hueRotate180 = floatArrayOf(
        -0.574f, 1.430f, 0.144f, 0f, 0f,
        0.426f, 0.430f, 0.144f, 0f, 0f,
        0.426f, 1.430f, -0.856f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    val brightness = scaleMatrix(0.85f, offset = 0f)
    val contrast = scaleMatrix(0.9f, offset = 255f * (0.5f - 0.5f * 0.9f))
    val s = 0.6f
    val saturate = floatArrayOf(
        0.213f + 0.787f * s, 0.715f - 0.715f * s, 0.072f - 0.072f * s, 0f, 0f,
        0.213f - 0.213f * s, 0.715f + 0.285f * s, 0.072f - 0.072f * s, 0f, 0f,
        0.213f - 0.213f * s, 0.715f - 0.715f * s, 0.072f + 0.928f * s, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    return listOf(hueRotate180, brightness, contrast, saturate).fold(invert) { result, next -> next.after(result) }
}

private fun scaleMatrix(scale: Float, offset: Float) = floatArrayOf(
    scale, 0f, 0f, 0f, offset,
    0f, scale, 0f, 0f, offset,
    0f, 0f, scale, 0f, offset,
    0f, 0f, 0f, 1f, 0f,
)

/** This 4×5 colour matrix applied after [first]. */
private fun FloatArray.after(first: FloatArray): FloatArray = FloatArray(20) { index ->
    val row = index / 5
    val column = index % 5
    var sum = (0 until 4).sumOf { k -> (this[row * 5 + k] * first[k * 5 + column]).toDouble() }.toFloat()
    if (column == 4) sum += this[row * 5 + 4]
    sum
}

/** Applies a 4×5 colour matrix to an RGBA colour (0–255), unclamped. For tests. */
internal fun FloatArray.applyTo(rgba: FloatArray): FloatArray = FloatArray(4) { row ->
    (0 until 4).sumOf { k -> (this[row * 5 + k] * rgba[k]).toDouble() }.toFloat() + this[row * 5 + 4]
}
