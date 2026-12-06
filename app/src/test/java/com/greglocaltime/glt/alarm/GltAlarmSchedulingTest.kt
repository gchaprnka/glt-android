package com.greglocaltime.glt.alarm

import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.nextGltAlarmMillis
import com.greglocaltime.glt.data.GltSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GltAlarmSchedulingTest {

    private val day = 86_400_000L
    private val now = 1767268800000L // 2026-01-01T12:00Z
    private val today = GltCalculator.epochDayOf(now)
    private val todayOffset = GltCalculator().offsetMinutes(now, 39.29, -76.61)
    private val on = GltSettings(
        alarmEnabled = true,
        alarmMinutes = 20 * 60, // ~21:53 UTC today
        offsetMinutes = todayOffset,
        offsetUtcEpochDay = today,
    )

    @Test
    fun off_hasNoRing() {
        assertNull(GltAlarm.nextRingMillis(on.copy(alarmEnabled = false), now))
    }

    @Test
    fun usesTheAppsOffsetForToday() {
        val expected = nextGltAlarmMillis(20 * 60, now, 39.29, -76.61, 1200.0, todayOffset)
        assertEquals(expected, GltAlarm.nextRingMillis(on, now))
        assertEquals(today, GltCalculator.epochDayOf(expected))
    }

    @Test
    fun staleOffset_isBroughtForwardAnchoredOnIt() {
        // App not opened since yesterday: today's offset is derived from yesterday's, as the app would.
        val yesterday = GltCalculator().offsetMinutes(now - day, 39.29, -76.61)
        val stale = on.copy(offsetMinutes = yesterday, offsetUtcEpochDay = today - 1)
        assertTrue(yesterday != todayOffset)
        assertEquals(GltAlarm.nextRingMillis(on, now), GltAlarm.nextRingMillis(stale, now))
    }

    @Test
    fun justRang_skipsToTheNextDay() {
        val ring = GltAlarm.nextRingMillis(on, now)!!
        val afterRinging = on.copy(alarmLastRungMillis = ring)
        // Even if asked again right away (e.g. the app opening during the ring), it's tomorrow's.
        val next = GltAlarm.nextRingMillis(afterRinging, ring + 1)!!
        assertTrue(next - ring > day - 5 * 60_000)
    }
}
