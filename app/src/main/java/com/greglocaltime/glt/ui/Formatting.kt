package com.greglocaltime.glt.ui

import com.greglocaltime.glt.data.GltSettings
import java.math.BigDecimal
import java.math.RoundingMode

// Clock/time formatting shared with the watch lives in :core (com.greglocaltime.glt.core.ClockFormat).
// What's here is only for the phone's settings sheet: typing coordinates.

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
