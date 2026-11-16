package com.greglocaltime.glt.widget

// The GLT zone ID for TextClock (gltTimeZoneId) is shared with the watch: see :core GltTimeZone.kt.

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
