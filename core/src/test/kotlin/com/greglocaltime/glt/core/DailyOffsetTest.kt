package com.greglocaltime.glt.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DailyOffsetTest {

    private val day = 86_400_000L
    private val jan1Noon = 1767268800000L // 2026-01-01T12:00Z
    private val today = GltCalculator.epochDayOf(jan1Noon)

    @Test
    fun noPreviousOffset_computesWithNominalAnchor() {
        val result = recomputeOffsetIfNeeded(jan1Noon, 39.29, -76.61, 1200.0, null, null)!!
        assertEquals(today, result.utcEpochDay)
        assertEquals(-112.8731132913656, result.offsetMinutes, 0.01) // BALTIMORE_CHAIN day 0
    }

    @Test
    fun sameDayCached_returnsNull() {
        assertNull(recomputeOffsetIfNeeded(jan1Noon + 3_600_000, 39.29, -76.61, 1200.0, -112.87, today))
    }

    @Test
    fun cachedDayButNoOffset_recomputes() {
        assertNotNull(recomputeOffsetIfNeeded(jan1Noon, 39.29, -76.61, 1200.0, null, today))
    }

    @Test
    fun newDay_recomputesAnchoredOnPrevious() {
        val result = recomputeOffsetIfNeeded(jan1Noon + day, 39.29, -76.61, 1200.0, 1000.0, today)!!
        assertEquals(today + 1, result.utcEpochDay)
        val expected = GltCalculator().offsetMinutes(jan1Noon + day, 39.29, -76.61, 1000.0)
        assertEquals(expected, result.offsetMinutes, 0.0)
        assertEquals(1000.0, result.offsetMinutes, 720.0) // stays on the branch near +1000
    }

    @Test
    fun invalidatedSameDay_recomputesAnchoredOnPrevious() {
        val result = recomputeOffsetIfNeeded(jan1Noon, -33.87, 151.21, 1200.0, -112.87, null)!!
        val expected = GltCalculator().offsetMinutes(jan1Noon, -33.87, 151.21, -112.87)
        assertEquals(expected, result.offsetMinutes, 0.0)
    }

    @Test
    fun usesTargetSunset() {
        val at2000 = recomputeOffsetIfNeeded(jan1Noon, 39.29, -76.61, 1200.0, null, null)!!
        val at1830 = recomputeOffsetIfNeeded(jan1Noon, 39.29, -76.61, 1110.0, null, null)!!
        assertEquals(-90.0, at1830.offsetMinutes - at2000.offsetMinutes, 1e-9)
    }
}
