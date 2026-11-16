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
    fun missingOrInvalidTargetIsIgnored() {
        assertNull(SyncedSettings.fromValues(null, SyncedSettings.CLOCK_24H))
        assertNull(SyncedSettings.fromValues(-1, null))
        assertNull(SyncedSettings.fromValues(24 * 60, null))
        assertEquals(0, SyncedSettings.fromValues(0, null)!!.targetSunsetMinutes)
    }
}
