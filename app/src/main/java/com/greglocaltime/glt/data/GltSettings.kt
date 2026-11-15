package com.greglocaltime.glt.data

import com.greglocaltime.glt.core.GltCalculator

enum class LocationSource { DEFAULT, GPS, MANUAL }

/** Everything GLT persists. Defaults match the web app (Baltimore, sunset at 20:00). */
data class GltSettings(
    val latitude: Double = DEFAULT_LATITUDE,
    val longitude: Double = DEFAULT_LONGITUDE,
    val locationSource: LocationSource = LocationSource.DEFAULT,
    val targetSunsetMinutes: Int = GltCalculator.DEFAULT_TARGET_SUNSET_MINUTES.toInt(),
    /** Last computed offset; kept across location/target changes as the branch anchor. */
    val offsetMinutes: Double? = null,
    /** UTC day [offsetMinutes] is valid for; null means "recompute now". */
    val offsetUtcEpochDay: Long? = null,
    /** 24-hour (true) or 12-hour (false) clock; null follows the device setting. */
    val use24HourClock: Boolean? = null,
) {
    companion object {
        const val DEFAULT_LATITUDE = 39.29
        const val DEFAULT_LONGITUDE = -76.61
        const val MINUTES_PER_DAY = 24 * 60

        fun isValidLatitude(value: Double) = value in -90.0..90.0
        fun isValidLongitude(value: Double) = value in -180.0..180.0
    }
}
