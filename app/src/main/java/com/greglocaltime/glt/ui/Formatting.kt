package com.greglocaltime.glt.ui

import com.greglocaltime.glt.data.GltSettings
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/** A clock reading split like the web app's `fmtParts`: [meridiem] is null on a 24-hour clock. */
data class ClockText(val time: String, val meridiem: String?)

/** GLT wall-clock time: UTC shifted by the offset (same as the web app). */
internal fun formatGltTime(nowMillis: Long, offsetMinutes: Double, use24Hour: Boolean): ClockText =
    formatSecondOfDay(shiftedSecondOfDay(nowMillis, offsetMinutes), use24Hour)

/** GLT minutes after midnight, whole seconds included (the web app's `gltMinutesNow`, for the sky). */
internal fun gltMinutesOfDay(nowMillis: Long, offsetMinutes: Double): Double =
    shiftedSecondOfDay(nowMillis, offsetMinutes) / 60.0

/** Device wall-clock time in [zone]. */
internal fun formatZoneTime(nowMillis: Long, zone: ZoneId, use24Hour: Boolean): ClockText {
    val offsetSeconds = zone.rules.getOffset(Instant.ofEpochMilli(nowMillis)).totalSeconds
    return formatGltTime(nowMillis, offsetSeconds / 60.0, use24Hour)
}

/** Short zone label like the web app's: last IANA segment, underscores as spaces ("New York"). */
internal fun zoneLabel(zone: ZoneId): String = zone.id.substringAfterLast('/').replace('_', ' ')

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

/** Minutes after midnight as "20:00" or "8:00 PM" (the web app's `fmtTargetLabel`). */
internal fun formatMinutesOfDay(minutes: Int, use24Hour: Boolean): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (use24Hour) {
        String.format(Locale.ROOT, "%02d:%02d", h, m)
    } else {
        String.format(Locale.ROOT, "%d:%02d %s", to12Hour(h), m, meridiem(h))
    }
}

private fun to12Hour(hour: Int) = (hour % 12).let { if (it == 0) 12 else it }
private fun meridiem(hour: Int) = if (hour >= 12) "PM" else "AM"

internal fun formatCoordinates(lat: Double, lon: Double): String =
    String.format(
        Locale.ROOT, "%.2f°%s, %.2f°%s",
        abs(lat), if (lat >= 0) "N" else "S",
        abs(lon), if (lon >= 0) "E" else "W",
    )

/** Text-field form of a coordinate: up to 4 decimals (~11 m), no trailing zeros. */
internal fun formatCoordinateInput(value: Double): String =
    BigDecimal(value).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** Parses a decimal latitude; accepts a comma decimal separator. Null if invalid or out of range. */
internal fun parseLatitude(text: String): Double? =
    parseDecimal(text)?.takeIf(GltSettings::isValidLatitude)

/** Parses a decimal longitude (west negative). Null if invalid or out of range. */
internal fun parseLongitude(text: String): Double? =
    parseDecimal(text)?.takeIf(GltSettings::isValidLongitude)

private fun parseDecimal(text: String): Double? =
    text.trim().replace(',', '.').replace('−', '-').toDoubleOrNull()?.takeIf { it.isFinite() }
