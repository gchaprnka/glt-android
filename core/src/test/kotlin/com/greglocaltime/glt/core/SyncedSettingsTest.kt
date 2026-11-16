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
    fun phoneLocationWinsWhenManualOrFresh() {
        val day = SyncedSettings.PHONE_FIX_MAX_AGE_MILLIS
        val now = 1_000_000_000_000L
        assertEquals(false, SyncedSettings().phoneLocationWins(now)) // no phone location
        val manual = SyncedSettings(1200, null, 1.0, 2.0, locationManual = true, locationFixMillis = now - 10 * day)
        assertEquals(true, manual.phoneLocationWins(now))
        val gps = SyncedSettings(1200, null, 1.0, 2.0, locationFixMillis = now - day + 1)
        assertEquals(true, gps.phoneLocationWins(now))
        assertEquals(false, gps.phoneLocationWins(now + 1)) // exactly 24 h old
        assertEquals(true, SyncedSettings(1200, null, 1.0, 2.0).phoneLocationWins(now)) // age unknown
    }

    @Test
    fun locationExtrasRoundTripAndNeedALocation() {
        val s = SyncedSettings(1200, null, 1.0, 2.0, locationManual = true, locationFixMillis = 5L)
        assertEquals(s, SyncedSettings.fromValues(1200, 0, 1.0, 2.0, true, 5L))
        val noLocation = SyncedSettings.fromValues(1200, 0, null, null, true, 5L)!!
        assertEquals(false, noLocation.locationManual)
        assertEquals(null, noLocation.locationFixMillis)
    }

    @Test
    fun missingOrInvalidTargetIsIgnored() {
        assertNull(SyncedSettings.fromValues(null, SyncedSettings.CLOCK_24H))
        assertNull(SyncedSettings.fromValues(-1, null))
        assertNull(SyncedSettings.fromValues(24 * 60, null))
        assertEquals(0, SyncedSettings.fromValues(0, null)!!.targetSunsetMinutes)
    }
}
