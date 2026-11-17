package com.greglocaltime.glt.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkTilesColorMatrixTest {

    private val matrix = darkTilesColorMatrix()

    @Test
    fun whiteLandBecomesNearBlack() {
        // invert → 0, brightness → 0, contrast(0.9) → 12.75, saturate leaves greys alone.
        assertArrayEquals(floatArrayOf(12.75f, 12.75f, 12.75f, 255f), matrix.applyTo(floatArrayOf(255f, 255f, 255f, 255f)), 0.5f)
    }

    @Test
    fun blackLabelsBecomeLight() {
        // invert → 255, brightness → 216.75, contrast → 207.8.
        assertArrayEquals(floatArrayOf(207.8f, 207.8f, 207.8f, 255f), matrix.applyTo(floatArrayOf(0f, 0f, 0f, 255f)), 0.5f)
    }

    @Test
    fun blueWaterStaysBlueish() {
        // OSM water (170, 211, 223): invert + hue-rotate(180) keeps its hue, so it reads as dark blue.
        val (r, g, b) = matrix.applyTo(floatArrayOf(170f, 211f, 223f, 255f)).toList()
        assertTrue("b=$b r=$r", b > r)
        assertTrue("b=$b g=$g", b >= g)
        assertTrue("dark: $b", b < 120f)
    }
}
