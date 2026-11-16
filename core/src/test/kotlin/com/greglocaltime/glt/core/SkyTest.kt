package com.greglocaltime.glt.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Expected values worked out from the web app's `updateSky`. */
class SkyTest {

    private fun rgb(r: Int, g: Int, b: Int) = (r shl 16) or (g shl 8) or b

    @Test
    fun atSunset_duskOverHorizon_fullSun() {
        val s = skyState(1200.0, 1200)
        assertEquals(rgb(74, 59, 107), s.topRgb)
        assertEquals(rgb(232, 115, 74), s.bottomRgb)
        assertEquals(1f, s.sunAlpha, 0f)
        assertEquals(0.08f + 1200f / 1440 * 0.84f, s.sunX, 1e-6f)
    }

    @Test
    fun eightHoursAfter_fullNight_noSun() {
        val s = skyState(1200.0 + 480, 1200) // 04:00, wraps to delta +480
        assertEquals(rgb(18, 24, 43), s.topRgb)
        assertEquals(rgb(74, 59, 107), s.bottomRgb)
        assertEquals(0f, s.sunAlpha, 0f)
    }

    @Test
    fun eightHoursBefore_fullDay_dimSunFloor() {
        val s = skyState(720.0, 1200)
        assertEquals(rgb(70, 110, 150), s.topRgb)
        assertEquals(rgb(130, 170, 190), s.bottomRgb)
        assertEquals(0.15f, s.sunAlpha, 1e-6f)
    }

    @Test
    fun halfwayAfterSunset_roundsLikeJs() {
        // delta 240 → t 0.5: top = mix(dusk, ink, .5) = (46, 41.5 → 42, 75).
        // bottom = mix(horizon, dusk, .8) = (105.6 → 106, 70.2 → 70, 100.4 → 100).
        val s = skyState(1440.0, 1200)
        assertEquals(rgb(46, 42, 75), s.topRgb)
        assertEquals(rgb(106, 70, 100), s.bottomRgb)
        assertEquals(1 - 0.5f * 1.3f, s.sunAlpha, 1e-6f)
    }

    @Test
    fun deltaWrapsAroundMidnight() {
        // 01:00 with a 23:00 target is 2 h after sunset, not 22 h before.
        assertEquals(skyState(1200.0 + 120, 1200).topRgb, skyState(60.0, 1380).topRgb)
        assertEquals(0.08f, skyState(0.0, 1200).sunX, 1e-6f)
    }
}
