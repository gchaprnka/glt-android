package com.greglocaltime.glt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GltAlarmTest {

    private val day = 86_400_000L
    private val jan1Noon = 1767268800000L // 2026-01-01T12:00Z
    private val lat = 39.29
    private val lon = -76.61
    private val target = 1200.0
    private val calculator = GltCalculator(target)

    /** The offset the app would have on [millis]'s UTC day, chained from [startOffset] on [startMillis]'s day. */
    private fun offsetOn(millis: Long, startMillis: Long, startOffset: Double): Double {
        var offset = startOffset
        for (d in GltCalculator.epochDayOf(startMillis) + 1..GltCalculator.epochDayOf(millis)) {
            offset = calculator.offsetMinutes(d * day, lat, lon, offset)
        }
        return offset
    }

    private fun next(alarm: Int, after: Long, todayOffset: Double?) =
        nextGltAlarmMillis(alarm, after, lat, lon, target, todayOffset)

    @Test
    fun ringsWhenTheGltClockReadsTheAlarmTime() {
        val todayOffset = calculator.offsetMinutes(jan1Noon, lat, lon)
        for (alarm in listOf(0, 7 * 60, 13 * 60 + 30, 23 * 60 + 59)) {
            val at = next(alarm, jan1Noon, todayOffset)
            val clock = formatGltTime(at, offsetOn(at, jan1Noon, todayOffset), use24Hour = true)
            assertEquals(String.format("%02d:%02d:00", alarm / 60, alarm % 60), clock.time)
            // And not a second earlier: it's the first instant with that reading.
            val before = formatGltTime(at - 1, offsetOn(at - 1, jan1Noon, todayOffset), use24Hour = true)
            assertTrue(before.time != clock.time)
        }
    }

    @Test
    fun nextOneIsWithinADay() {
        val todayOffset = calculator.offsetMinutes(jan1Noon, lat, lon)
        for (alarm in 0 until 1440 step 37) {
            val at = next(alarm, jan1Noon, todayOffset)
            assertTrue(at > jan1Noon)
            assertTrue(at - jan1Noon <= day + 5 * 60_000)
        }
    }

    @Test
    fun strictlyAfter_soRingingMovesOnToTheNextDay() {
        val todayOffset = calculator.offsetMinutes(jan1Noon, lat, lon)
        val first = next(7 * 60, jan1Noon, todayOffset)
        val second = next(7 * 60, first, offsetOn(first, jan1Noon, todayOffset))
        // About a day later; GLT's daily drift (here winter sunsets getting later) is a minute or so.
        assertTrue(abs(second - first - day) < 3 * 60_000)
        assertTrue(second != first + day) // it does drift
    }

    @Test
    fun withoutASavedOffset_computesOneLikeTheApp() {
        val fresh = calculator.offsetMinutes(jan1Noon, lat, lon)
        assertEquals(next(7 * 60, jan1Noon, fresh), next(7 * 60, jan1Noon, null))
    }

    @Test
    fun usesTheSavedOffsetForToday() {
        // Today's offset sets today's ring time (20:00 GLT is ~21:53 UTC, still today's UTC day).
        // Later days re-derive the offset from the sunset, so only today's ring moves.
        val todayOffset = calculator.offsetMinutes(jan1Noon, lat, lon)
        val at = next(20 * 60, jan1Noon, todayOffset)
        assertEquals(GltCalculator.epochDayOf(jan1Noon), GltCalculator.epochDayOf(at))
        val shifted = next(20 * 60, jan1Noon, todayOffset - 10)
        assertEquals(10 * 60_000L, shifted - at)
    }

    @Test
    fun forwardStepAtUtcMidnight_ringsAtMidnightInsteadOfSkippingADay() {
        // Oslo in October: sunsets ~4 min earlier each day, so the offset steps forward ~4 min at UTC midnight.
        val lat = 59.91
        val lon = 10.75
        val oct10Noon = 1791633600000L // 2026-10-10T12:00Z
        val calc = GltCalculator(target)
        val today = calc.offsetMinutes(oct10Noon, lat, lon)
        val midnight = (GltCalculator.epochDayOf(oct10Noon) + 1) * day
        val tomorrow = calc.offsetMinutes(midnight, lat, lon, today)
        val beforeShift = (today * 60_000).toLong()
        val afterShift = (tomorrow * 60_000).toLong()
        assertTrue(afterShift - beforeShift > 2 * 60_000) // a step of over two minutes

        // A whole-minute reading the clock jumps over at midnight.
        val skippedFrom = Math.floorMod(midnight + beforeShift, day)
        val alarm = ((skippedFrom / 60_000 + 1) % 1440).toInt()
        assertTrue(Math.floorMod(alarm * 60_000L - skippedFrom, day) < afterShift - beforeShift)

        assertEquals(midnight, nextGltAlarmMillis(alarm, oct10Noon, lat, lon, target, today))
    }
}
