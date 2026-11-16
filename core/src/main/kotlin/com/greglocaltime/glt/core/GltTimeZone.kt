package com.greglocaltime.glt.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Time-zone ID whose clock shows GLT: GLT is UTC + offset, and a custom "GMT+hh:mm" zone is exactly
 * that. Lets system-drawn clocks tick GLT on their own: the phone widget's `TextClock` and the
 * watch complication's time-format text.
 *
 * Zone offsets are whole minutes, so the GLT offset is rounded to the nearest minute: such clocks
 * change minute up to 30 s before/after the app (they don't show seconds).
 * Normalised to (-12 h, +12 h] because only the time of day matters and huge custom offsets
 * aren't valid zone IDs.
 */
fun gltTimeZoneId(offsetMinutes: Double): String {
    var minutes = offsetMinutes.roundToInt().mod(MINUTES_PER_DAY)
    if (minutes > MINUTES_PER_DAY / 2) minutes -= MINUTES_PER_DAY
    val sign = if (minutes < 0) '-' else '+'
    val a = abs(minutes)
    return String.format(Locale.ROOT, "GMT%c%02d:%02d", sign, a / 60, a % 60)
}

private const val MINUTES_PER_DAY = 24 * 60
