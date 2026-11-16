package com.greglocaltime.glt.widget

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Time-zone ID that makes a `TextClock` show GLT: GLT is UTC + offset, and a custom
 * "GMT+hh:mm" zone is exactly that, so the launcher ticks the clock with no app process running.
 *
 * Zone offsets are whole minutes, so the GLT offset is rounded to the nearest minute: the widget's
 * minute changes up to 30 s before/after the app's (the widget doesn't show seconds).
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

/** `TextClock` patterns for the time and the separate, smaller AM/PM. */
data class WidgetClockFormats(
    val time12: String,
    val time24: String,
    val meridiem12: String,
    val meridiem24: String,
)

/**
 * TextClock picks its 12- or 24-hour pattern from the device setting. To honour the app's own
 * choice, both patterns are set to the chosen style; null follows the device, like the app.
 */
fun widgetClockFormats(use24HourClock: Boolean?): WidgetClockFormats {
    val twelve = WidgetClockFormats(time12 = "h:mm", time24 = "h:mm", meridiem12 = "a", meridiem24 = "a")
    val twentyFour = WidgetClockFormats(time12 = "HH:mm", time24 = "HH:mm", meridiem12 = "", meridiem24 = "")
    return when (use24HourClock) {
        true -> twentyFour
        false -> twelve
        null -> WidgetClockFormats(time12 = "h:mm", time24 = "HH:mm", meridiem12 = "a", meridiem24 = "")
    }
}

/** Patterns (12-hour mode, 24-hour mode) for the small UTC and local clocks: AM/PM inline. */
fun smallClockFormats(use24HourClock: Boolean?): Pair<String, String> = when (use24HourClock) {
    true -> "HH:mm" to "HH:mm"
    false -> "h:mm a" to "h:mm a"
    null -> "h:mm a" to "HH:mm"
}

private const val MINUTES_PER_DAY = 24 * 60
