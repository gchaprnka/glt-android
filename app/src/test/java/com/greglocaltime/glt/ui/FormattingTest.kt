package com.greglocaltime.glt.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormattingTest {

    private val noonUtc = 1767268800000L // 2026-01-01T12:00:00Z

    @Test
    fun gltTime24Hour() {
        assertEquals(ClockText("10:06:43", null), formatGltTime(noonUtc, -113.28, use24Hour = true))
    }

    @Test
    fun gltTime12Hour() {
        assertEquals(ClockText("10:06:43", "AM"), formatGltTime(noonUtc, -113.28, use24Hour = false))
        assertEquals(ClockText("12:00:00", "PM"), formatGltTime(noonUtc, 0.0, use24Hour = false))
        assertEquals(ClockText("12:00:00", "AM"), formatGltTime(noonUtc, 720.0, use24Hour = false))
        assertEquals(ClockText("11:30:00", "PM"), formatGltTime(noonUtc, 690.0, use24Hour = false))
    }

    @Test
    fun gltTimeWrapsAcrossMidnight() {
        assertEquals(ClockText("23:00:00", null), formatGltTime(noonUtc, -780.0, use24Hour = true))
        assertEquals(ClockText("01:00:00", null), formatGltTime(noonUtc, 780.0, use24Hour = true))
    }

    @Test
    fun zoneTimeAndLabel() {
        val ny = java.time.ZoneId.of("America/New_York") // EST in January: UTC-5
        assertEquals(ClockText("07:00:00", null), formatZoneTime(noonUtc, ny, use24Hour = true))
        assertEquals("New York", zoneLabel(ny))
        assertEquals("UTC", zoneLabel(java.time.ZoneId.of("UTC")))
    }

    @Test
    fun gltMinutesIncludeWholeSeconds() {
        assertEquals(606 + 43 / 60.0, gltMinutesOfDay(noonUtc, -113.28), 1e-9)
    }

    @Test
    fun minutesOfDay() {
        assertEquals("20:00", formatMinutesOfDay(1200, use24Hour = true))
        assertEquals("8:00 PM", formatMinutesOfDay(1200, use24Hour = false))
        assertEquals("12:05 AM", formatMinutesOfDay(5, use24Hour = false))
        assertEquals("12:30 PM", formatMinutesOfDay(750, use24Hour = false))
        assertEquals("00:05", formatMinutesOfDay(5, use24Hour = true))
    }

    @Test
    fun coordinateInputRoundTrips() {
        assertEquals("39.29", formatCoordinateInput(39.29))
        assertEquals("-76.61", formatCoordinateInput(-76.61))
        assertEquals("0", formatCoordinateInput(0.0))
        assertEquals("151.2093", formatCoordinateInput(151.20929999))
        assertEquals(39.29, parseLatitude(formatCoordinateInput(39.29))!!, 0.0)
    }

    @Test
    fun parsesCoordinates() {
        assertEquals(-33.87, parseLatitude(" -33.87 ")!!, 0.0)
        assertEquals(-33.87, parseLatitude("-33,87")!!, 0.0)
        assertEquals(-76.61, parseLongitude("−76.61")!!, 0.0)
        assertEquals(180.0, parseLongitude("180")!!, 0.0)
    }

    @Test
    fun rejectsInvalidCoordinates() {
        assertNull(parseLatitude(""))
        assertNull(parseLatitude("-"))
        assertNull(parseLatitude("90.01"))
        assertNull(parseLatitude("NaN"))
        assertNull(parseLongitude("-180.5"))
        assertNull(parseLongitude("Infinity"))
        assertNull(parseLongitude("abc"))
    }
}
