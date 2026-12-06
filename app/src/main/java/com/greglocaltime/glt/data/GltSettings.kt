package com.greglocaltime.glt.data

import com.greglocaltime.glt.core.GltCalculator

enum class LocationSource { DEFAULT, GPS, MANUAL }

/** Everything GLT persists. Defaults match the web app (Baltimore, sunset at 20:00). */
data class GltSettings(
    val latitude: Double = DEFAULT_LATITUDE,
    val longitude: Double = DEFAULT_LONGITUDE,
    val locationSource: LocationSource = LocationSource.DEFAULT,
    /** When the last GPS fix was taken (epoch ms); null for manual/default locations. */
    val locationFixMillis: Long? = null,
    val targetSunsetMinutes: Int = GltCalculator.DEFAULT_TARGET_SUNSET_MINUTES.toInt(),
    /** Last computed offset; kept across location/target changes as the branch anchor. */
    val offsetMinutes: Double? = null,
    /** UTC day [offsetMinutes] is valid for; null means "recompute now". */
    val offsetUtcEpochDay: Long? = null,
    /** 24-hour (true) or 12-hour (false) clock; null follows the device setting. */
    val use24HourClock: Boolean? = null,
    /** Place name for the current coordinates ("Sydney, New South Wales"), or null if not looked up. */
    val placeName: String? = null,
    /** Opt-in: add GPS fixes (rounded) to the public map. Off by default. */
    val shareOnMap: Boolean = false,
    /** When a point was last sent to the public map, for the once-an-hour limit. */
    val lastSharedMillis: Long? = null,
    /** The daily alarm, in GLT minutes after midnight (rings when the GLT clock reads it). */
    val alarmMinutes: Int = DEFAULT_ALARM_MINUTES,
    val alarmEnabled: Boolean = false,
    /** When the alarm last rang, so a repeated reading around UTC midnight can't ring it twice. */
    val alarmLastRungMillis: Long? = null,
) {
    /** Place name to show; the default location has a fixed one, like the web app. */
    val displayPlaceName: String?
        get() = if (locationSource == LocationSource.DEFAULT) DEFAULT_PLACE_NAME else placeName

    companion object {
        const val DEFAULT_LATITUDE = 39.29
        const val DEFAULT_LONGITUDE = -76.61
        const val DEFAULT_PLACE_NAME = "Baltimore, MD"
        const val MINUTES_PER_DAY = 24 * 60
        const val DEFAULT_ALARM_MINUTES = 7 * 60

        fun isValidLatitude(value: Double) = value in -90.0..90.0
        fun isValidLongitude(value: Double) = value in -180.0..180.0
    }
}
