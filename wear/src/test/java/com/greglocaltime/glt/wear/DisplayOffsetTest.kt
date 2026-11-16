package com.greglocaltime.glt.wear

import com.greglocaltime.glt.core.formatGltTime
import com.greglocaltime.glt.core.gltTimeZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayOffsetTest {

    @Test
    fun interactiveKeepsExactOffset() {
        assertEquals(683.4, displayOffsetMinutes(683.4, ambient = false), 0.0)
        assertEquals(-113.28, displayOffsetMinutes(-113.28, ambient = false), 0.0)
    }

    @Test
    fun ambientRoundsLikeTheComplicationZone() {
        assertEquals(683.0, displayOffsetMinutes(683.4, ambient = true), 0.0)
        assertEquals(-113.0, displayOffsetMinutes(-113.28, ambient = true), 0.0)
        assertEquals(684.0, displayOffsetMinutes(683.6, ambient = true), 0.0)
        // Same whole minutes as the complication's "GMT+11:23" zone.
        assertEquals("GMT+11:23", gltTimeZoneId(displayOffsetMinutes(683.4, ambient = true)))
    }

    @Test
    fun ambientMinuteChangesOnTheDeviceMinute() {
        // 2026-11-16 08:54:47Z, Sydney +11:23:24 → exact GLT 20:18:11, already past 20:18.
        val t = 1794819287000L
        assertEquals("8:18:11", formatGltTime(t, 683.4, false).time)
        // Ambient last redrew at the device tick 08:54:00 and must not lag a whole minute:
        // with the rounded offset, 08:54:00 → 20:17:00 and 08:55:00 → 20:18:00.
        val tick = t - t % 60_000
        assertEquals("8:17:00", formatGltTime(tick, displayOffsetMinutes(683.4, true), false).time)
        assertEquals("8:18:00", formatGltTime(tick + 60_000, displayOffsetMinutes(683.4, true), false).time)
    }
}
