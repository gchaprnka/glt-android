package com.greglocaltime.glt.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class WidgetClockTest {

    @Test
    fun zoneIdRoundsOffsetToNearestMinute() {
        assertEquals("GMT+11:23", gltTimeZoneId(683.4)) // Sydney, +11.39 h
        assertEquals("GMT-01:53", gltTimeZoneId(-113.28)) // Baltimore, -1.89 h
        assertEquals("GMT-01:53", gltTimeZoneId(-113.5)) // halves round toward +inf: -113.5 → -113
        assertEquals("GMT+00:00", gltTimeZoneId(0.2))
    }

    @Test
    fun zoneIdWrapsToWithinTwelveHours() {
        assertEquals("GMT-11:00", gltTimeZoneId(13 * 60.0)) // same time of day as +13 h
        assertEquals("GMT+12:00", gltTimeZoneId(-12 * 60.0))
        assertEquals("GMT+01:00", gltTimeZoneId(25 * 60.0))
    }

    @Test
    fun zoneIdIsAValidCustomZone() {
        for (id in listOf(gltTimeZoneId(683.4), gltTimeZoneId(-113.28), gltTimeZoneId(720.0))) {
            val zone = TimeZone.getTimeZone(id)
            assertEquals(id, zone.id) // unknown IDs would fall back to "GMT"
        }
        assertEquals(683 * 60_000, TimeZone.getTimeZone(gltTimeZoneId(683.4)).rawOffset)
    }

    @Test
    fun clockFormatsFollowAppChoiceOrDevice() {
        assertEquals(WidgetClockFormats("HH:mm", "HH:mm", "", ""), widgetClockFormats(true))
        assertEquals(WidgetClockFormats("h:mm", "h:mm", "a", "a"), widgetClockFormats(false))
        assertEquals(WidgetClockFormats("h:mm", "HH:mm", "a", ""), widgetClockFormats(null))
    }
}
