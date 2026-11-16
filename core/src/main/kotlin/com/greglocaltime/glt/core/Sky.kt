package com.greglocaltime.glt.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Sky gradient and sun dot for a GLT time. Port of the web app's `updateSky`.
 *
 * @property topRgb gradient top colour as 0xRRGGBB
 * @property bottomRgb gradient bottom colour as 0xRRGGBB
 * @property sunX sun's horizontal position as a fraction of the width (0.08 at 00:00 → 0.92 at 24:00)
 * @property sunAlpha sun opacity, 0..1
 */
data class SkyState(val topRgb: Int, val bottomRgb: Int, val sunX: Float, val sunAlpha: Float)

private val INK = intArrayOf(18, 24, 43)
private val DUSK = intArrayOf(74, 59, 107)
private val HORIZON = intArrayOf(232, 115, 74)
private val DAY_TOP = intArrayOf(70, 110, 150)
private val DAY_BOTTOM = intArrayOf(130, 170, 190)

/** @param gltMinutesNow GLT minutes after midnight (fractional), @param targetMinutes sunset target. */
fun skyState(gltMinutesNow: Double, targetMinutes: Int): SkyState {
    var delta = gltMinutesNow - targetMinutes
    if (delta > 720) delta -= 1440
    if (delta < -720) delta += 1440
    val t = min(abs(delta) / 480, 1.0)

    val top: Int
    val bottom: Int
    val sunAlpha: Double
    if (delta >= 0) { // after sunset: dusk deepening to night
        top = mix(DUSK, INK, t)
        bottom = mix(HORIZON, DUSK, min(t * 1.6, 1.0))
        sunAlpha = max(0.0, 1 - t * 1.3)
    } else { // before sunset: daytime blues warming to dusk
        top = mix(DUSK, DAY_TOP, t)
        bottom = mix(HORIZON, DAY_BOTTOM, t)
        sunAlpha = max(0.15, 1 - t)
    }

    val frac = ((gltMinutesNow % 1440) + 1440) % 1440 / 1440
    return SkyState(top, bottom, (0.08 + frac * 0.84).toFloat(), sunAlpha.toFloat())
}

/** Channel-wise lerp with JS `Math.round` (all values here are non-negative). */
private fun mix(a: IntArray, b: IntArray, t: Double): Int =
    (0..2).fold(0) { rgb, i -> (rgb shl 8) or floor(a[i] + (b[i] - a[i]) * t + 0.5).toInt() }
