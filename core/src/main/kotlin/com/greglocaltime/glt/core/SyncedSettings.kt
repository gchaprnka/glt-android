package com.greglocaltime.glt.core

/**
 * The phone settings the watch follows, sent over the Wearable Data Layer: sunset target, clock
 * format and, once the phone has one (GPS or manual), its location. Without a phone location the
 * watch uses its own.
 */
data class SyncedSettings(
    val targetSunsetMinutes: Int = GltCalculator.DEFAULT_TARGET_SUNSET_MINUTES.toInt(),
    /** 24-hour (true) or 12-hour (false); null follows the device, as on the phone. */
    val use24HourClock: Boolean? = null,
    /** The phone's location, or null while it's still on the default. Both set or both null. */
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    init {
        require((latitude == null) == (longitude == null)) { "Latitude and longitude go together" }
    }

    val hasLocation: Boolean get() = latitude != null && longitude != null

    /** [use24HourClock] as an Int, since a Data Layer DataMap has no nullable boolean. */
    val clockFormatCode: Int
        get() = when (use24HourClock) {
            null -> CLOCK_DEVICE
            true -> CLOCK_24H
            false -> CLOCK_12H
        }

    companion object {
        /** Data item path; the phone owns it, the watch listens to it. */
        const val PATH = "/glt/settings"
        const val KEY_TARGET = "target_sunset_minutes"
        const val KEY_CLOCK_FORMAT = "clock_format"
        /** Absent while the phone has no location of its own. */
        const val KEY_LATITUDE = "latitude"
        const val KEY_LONGITUDE = "longitude"

        const val CLOCK_DEVICE = 0
        const val CLOCK_12H = 12
        const val CLOCK_24H = 24

        /**
         * From raw DataMap values; null if the target is missing or out of range (ignore the item).
         * An incomplete or invalid location is dropped (the watch then uses its own).
         */
        fun fromValues(
            targetSunsetMinutes: Int?,
            clockFormatCode: Int?,
            latitude: Double? = null,
            longitude: Double? = null,
        ): SyncedSettings? {
            if (targetSunsetMinutes == null || targetSunsetMinutes !in 0 until 24 * 60) return null
            val use24 = when (clockFormatCode) {
                CLOCK_24H -> true
                CLOCK_12H -> false
                else -> null
            }
            val validLocation = latitude != null && longitude != null &&
                latitude in -90.0..90.0 && longitude in -180.0..180.0
            return SyncedSettings(
                targetSunsetMinutes,
                use24,
                latitude.takeIf { validLocation },
                longitude.takeIf { validLocation },
            )
        }
    }
}
