package com.greglocaltime.glt.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Coordinate entry for the settings sheet. Clock formatting is tested in :core (ClockFormatTest). */
class FormattingTest {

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
