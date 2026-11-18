package com.greglocaltime.glt.core

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/** A clock reading split like the web app's `fmtParts`: [meridiem] is null on a 24-hour clock. */
data class ClockText(val time: String, val meridiem: String?)

/** GLT wall-clock time: UTC shifted by the offset (same as the web app). */
fun formatGltTime(nowMillis: Long, offsetMinutes: Double, use24Hour: Boolean): ClockText =
    formatSecondOfDay(shiftedSecondOfDay(nowMillis, offsetMinutes), use24Hour)

/** GLT minutes after midnight, whole seconds included (the web app's `gltMinutesNow`, for the sky). */
fun gltMinutesOfDay(nowMillis: Long, offsetMinutes: Double): Double =
    shiftedSecondOfDay(nowMillis, offsetMinutes) / 60.0

/** Device wall-clock time in [zone]. */
fun formatZoneTime(nowMillis: Long, zone: ZoneId, use24Hour: Boolean): ClockText {
    val offsetSeconds = zone.rules.getOffset(Instant.ofEpochMilli(nowMillis)).totalSeconds
    return formatGltTime(nowMillis, offsetSeconds / 60.0, use24Hour)
}

/** Short zone label like the web app's: last IANA segment, underscores as spaces ("New York"). */
fun zoneLabel(zone: ZoneId): String = zone.id.substringAfterLast('/').replace('_', ' ')

/** Minutes after midnight as "20:00" or "8:00 PM" (the web app's `fmtTargetLabel`). */
fun formatMinutesOfDay(minutes: Int, use24Hour: Boolean): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (use24Hour) {
        String.format(Locale.ROOT, "%02d:%02d", h, m)
    } else {
        String.format(Locale.ROOT, "%d:%02d %s", to12Hour(h), m, meridiem(h))
    }
}

/**
 * The middle dot between parts of a label ("Greg Local Time · right now"). It never appears in string
 * resources, not even as a placeholder: Google Play's generated translations turned a literal "·" into
 * the text "&#183;", and kept serving that cached text after the resource changed. Labels are built
 * from dot-free pieces with [dotted] instead.
 */
const val SEPARATOR = "·"

/** Joins label pieces with a spaced middle dot: dotted("GLT", "sunset 8:00 PM") = "GLT · sunset 8:00 PM". */
fun dotted(vararg parts: String): String = parts.joinToString(" $SEPARATOR ")

/** "33.87°S, 151.21°E", like the web app's location line. */
fun formatCoordinates(lat: Double, lon: Double): String =
    String.format(
        Locale.ROOT, "%.2f°%s, %.2f°%s",
        abs(lat), if (lat >= 0) "N" else "S",
        abs(lon), if (lon >= 0) "E" else "W",
    )

private fun shiftedSecondOfDay(nowMillis: Long, offsetMinutes: Double): Int =
    (nowMillis + (offsetMinutes * 60_000).toLong()).floorDiv(1_000L).mod(86_400L).toInt()

private fun formatSecondOfDay(secondOfDay: Int, use24Hour: Boolean): ClockText {
    val h = secondOfDay / 3_600
    val m = secondOfDay / 60 % 60
    val s = secondOfDay % 60
    return if (use24Hour) {
        ClockText(String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s), null)
    } else {
        ClockText(String.format(Locale.ROOT, "%d:%02d:%02d", to12Hour(h), m, s), meridiem(h))
    }
}

private fun to12Hour(hour: Int) = (hour % 12).let { if (it == 0) 12 else it }
private fun meridiem(hour: Int) = if (hour >= 12) "PM" else "AM"
