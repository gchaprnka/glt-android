package com.greglocaltime.glt.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutTest {

    @Test
    fun picksLayoutFromSize() {
        assertEquals(WidgetShape.SQUARE, widgetShape(150, 175)) // 2×2 on the Pixel-sized emulator
        assertEquals(WidgetShape.SQUARE, widgetShape(340, 175)) // 4×2: no room for the extra row
        assertEquals(WidgetShape.WIDE, widgetShape(340, 75)) // 4×1
        assertEquals(WidgetShape.WIDE, widgetShape(150, 75)) // 2×1
        assertEquals(WidgetShape.LARGE, widgetShape(340, 265)) // 4×3
        assertEquals(WidgetShape.SQUARE, widgetShape(150, 400)) // tall but narrow
    }

    @Test
    fun clockSizeFitsEachLayout() {
        // 2×2: width-bound (150 * 0.85 / 3.5 ≈ 36), unchanged from the original widget.
        assertEquals(36.4f, widgetTimeTextDp(WidgetShape.SQUARE, 150, 175), 0.1f)
        // 4×1: height-bound (75 * 0.8 * 0.62 ≈ 37).
        assertEquals(37.2f, widgetTimeTextDp(WidgetShape.WIDE, 340, 75), 0.1f)
        // 4×3: width-bound, below the large cap.
        assertEquals(82.6f, widgetTimeTextDp(WidgetShape.LARGE, 340, 400), 0.1f)
        // Never tiny, never huge.
        assertEquals(18f, widgetTimeTextDp(WidgetShape.WIDE, 100, 20), 0f)
        assertEquals(72f, widgetTimeTextDp(WidgetShape.SQUARE, 1000, 1000), 0f)
    }

    @Test
    fun shortTextOnNarrowWidgets() {
        assertTrue(widgetUsesShortEyebrow(WidgetShape.SQUARE, 150))
        assertFalse(widgetUsesShortEyebrow(WidgetShape.SQUARE, 340))
        assertTrue(widgetUsesShortEyebrow(WidgetShape.WIDE, 250))
        assertFalse(widgetUsesShortEyebrow(WidgetShape.WIDE, 340))
        // 4×1 (340 dp): the full eyebrow fits, "Darlinghurst, New South Wales" doesn't.
        assertTrue(widgetUsesShortPlace(WidgetShape.WIDE, 340))
        assertFalse(widgetUsesShortPlace(WidgetShape.WIDE, 420))
        assertFalse(widgetUsesShortPlace(WidgetShape.LARGE, 340))
    }

    @Test
    fun placeIsHiddenOnTheLockScreen() {
        assertEquals(android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD, WIDGET_CATEGORY_KEYGUARD)
        assertTrue(widgetShowsPlace(1)) // WIDGET_CATEGORY_HOME_SCREEN
        assertTrue(widgetShowsPlace(0)) // not reported yet
        assertFalse(widgetShowsPlace(WIDGET_CATEGORY_KEYGUARD))
        assertFalse(widgetShowsPlace(1 or WIDGET_CATEGORY_KEYGUARD))
    }

    @Test
    fun smallClockFormats() {
        assertEquals("HH:mm" to "HH:mm", smallClockFormats(true))
        assertEquals("h:mm a" to "h:mm a", smallClockFormats(false))
        assertEquals("h:mm a" to "HH:mm", smallClockFormats(null))
    }
}
