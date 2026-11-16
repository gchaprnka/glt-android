package com.greglocaltime.glt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncedSettingsTest {

    @Test
    fun clockFormatRoundTrips() {
        for (use24 in listOf(null, true, false)) {
            val s = SyncedSettings(19 * 60 + 30, use24)
            assertEquals(s, SyncedSettings.fromValues(s.targetSunsetMinutes, s.clockFormatCode))
        }
    }

    @Test
    fun unknownClockFormatFollowsDevice() {
        assertNull(SyncedSettings.fromValues(1200, 7)!!.use24HourClock)
        assertNull(SyncedSettings.fromValues(1200, null)!!.use24HourClock)
    }

    @Test
    fun locationRoundTripsAndIsOptional() {
        val s = SyncedSettings(1200, true, -33.87, 151.21)
        assertEquals(s, SyncedSettings.fromValues(1200, s.clockFormatCode, -33.87, 151.21))
        assertEquals(true, s.hasLocation)
        assertEquals(false, SyncedSettings.fromValues(1200, null)!!.hasLocation)
    }

    @Test
    fun incompleteOrInvalidLocationIsDropped() {
        assertEquals(false, SyncedSettings.fromValues(1200, null, -33.87, null)!!.hasLocation)
        assertEquals(false, SyncedSettings.fromValues(1200, null, 91.0, 0.0)!!.hasLocation)
        assertEquals(false, SyncedSettings.fromValues(1200, null, 0.0, 181.0)!!.hasLocation)
    }

    @Test
    fun missingOrInvalidTargetIsIgnored() {
        assertNull(SyncedSettings.fromValues(null, SyncedSettings.CLOCK_24H))
        assertNull(SyncedSettings.fromValues(-1, null))
        assertNull(SyncedSettings.fromValues(24 * 60, null))
        assertEquals(0, SyncedSettings.fromValues(0, null)!!.targetSunsetMinutes)
    }
}
