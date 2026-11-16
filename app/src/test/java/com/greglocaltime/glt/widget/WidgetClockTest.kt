package com.greglocaltime.glt.widget

import org.junit.Assert.assertEquals
import org.junit.Test

/** The GLT zone ID itself is tested in :core (GltTimeZoneTest). */
class WidgetClockTest {

    @Test
    fun clockFormatsFollowAppChoiceOrDevice() {
        assertEquals(WidgetClockFormats("HH:mm", "HH:mm", "", ""), widgetClockFormats(true))
        assertEquals(WidgetClockFormats("h:mm", "h:mm", "a", "a"), widgetClockFormats(false))
        assertEquals(WidgetClockFormats("h:mm", "HH:mm", "a", ""), widgetClockFormats(null))
    }
}
