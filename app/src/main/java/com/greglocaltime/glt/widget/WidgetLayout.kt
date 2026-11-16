package com.greglocaltime.glt.widget

import com.greglocaltime.glt.R
import kotlin.math.min

/**
 * The widget picks one of three layouts from its current size (it re-renders on every resize).
 * [horizonY] is where the horizon and sun sit, as a fraction of the height; content stays above it,
 * except the large layout's UTC / local / offset row, which sits in the sky below the horizon.
 */
enum class WidgetShape(val layoutRes: Int, val horizonY: Float) {
    /** About 2×2: eyebrow, clock, place, stacked (the original layout). */
    SQUARE(R.layout.glt_widget, 0.62f),

    /** One row high (4×1): clock on the left, eyebrow and place on the right; horizon low. */
    WIDE(R.layout.glt_widget_wide, 0.8f),

    /** Three or more rows: SQUARE plus the app's UTC / local / offset row. */
    LARGE(R.layout.glt_widget_large, 0.55f),
}

/** Size thresholds in dp (a launcher cell is roughly 70–100 dp). */
fun widgetShape(widthDp: Int, heightDp: Int): WidgetShape = when {
    heightDp < WIDE_MAX_HEIGHT_DP -> WidgetShape.WIDE
    widthDp >= LARGE_MIN_WIDTH_DP && heightDp >= LARGE_MIN_HEIGHT_DP -> WidgetShape.LARGE
    else -> WidgetShape.SQUARE
}

/**
 * Clock text size in dp, like the app's clamp(): bounded by width ("12:59" plus a small AM/PM is
 * about 3.5 em of monospace) and by the height available above the horizon (minus the small lines).
 */
fun widgetTimeTextDp(shape: WidgetShape, widthDp: Int, heightDp: Int): Float = when (shape) {
    WidgetShape.SQUARE ->
        min(widthDp * 0.85f / 3.5f, (heightDp * shape.horizonY - 44f) / 1.15f).coerceIn(20f, 72f)
    // The clock gets about half the width; the eyebrow/place column the rest.
    WidgetShape.WIDE ->
        min(widthDp * 0.5f / 3.5f, heightDp * shape.horizonY * 0.62f).coerceIn(18f, 56f)
    WidgetShape.LARGE ->
        min(widthDp * 0.85f / 3.5f, (heightDp * shape.horizonY - 44f) / 1.15f).coerceIn(20f, 96f)
}

/** Narrow widgets drop "GLT ·" from the eyebrow. */
fun widgetUsesShortEyebrow(shape: WidgetShape, widthDp: Int): Boolean = when (shape) {
    WidgetShape.WIDE -> widthDp < 300
    else -> widthDp < 200
}

/**
 * Narrow widgets show just the place ("Darlinghurst"), not the region. The wide layout's text
 * column is only ~45 % of the width, so it needs much more room than the stacked layouts.
 */
fun widgetUsesShortPlace(shape: WidgetShape, widthDp: Int): Boolean = when (shape) {
    WidgetShape.WIDE -> widthDp < 400
    else -> widthDp < 200
}

/**
 * Whether to show the place name/coordinates. Not on the lock screen: anyone holding the locked
 * phone could read where its owner is. [hostCategory] is the widget's
 * `AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY` (a `AppWidgetProviderInfo.WIDGET_CATEGORY_*` value).
 */
fun widgetShowsPlace(hostCategory: Int): Boolean = hostCategory and WIDGET_CATEGORY_KEYGUARD == 0

/** `AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD` (kept here so this file stays pure). */
internal const val WIDGET_CATEGORY_KEYGUARD = 2

private const val WIDE_MAX_HEIGHT_DP = 110
private const val LARGE_MIN_WIDTH_DP = 250
private const val LARGE_MIN_HEIGHT_DP = 220
