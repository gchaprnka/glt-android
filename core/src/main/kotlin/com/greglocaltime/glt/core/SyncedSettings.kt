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
    /** Entered by hand on the phone: always wins over the watch's own fixes. */
    val locationManual: Boolean = false,
    /** When the phone got its GPS fix (epoch ms); null if unknown or manual. */
    val locationFixMillis: Long? = null,
) {
    init {
        require((latitude == null) == (longitude == null)) { "Latitude and longitude go together" }
    }

    val hasLocation: Boolean get() = latitude != null && longitude != null

    /**
     * Whether the phone's location should still be used instead of the watch's own fix: always if
     * entered by hand, otherwise while the phone's GPS fix is under [PHONE_FIX_MAX_AGE_MILLIS] old
     * (the phone only looks up its location when its app is opened). Unknown age counts as fresh.
     */
    fun phoneLocationWins(nowMillis: Long): Boolean {
        if (!hasLocation) return false
        if (locationManual) return true
        val fixedAt = locationFixMillis ?: return true
        return nowMillis - fixedAt < PHONE_FIX_MAX_AGE_MILLIS
    }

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
        const val KEY_LOCATION_MANUAL = "location_manual"
        const val KEY_LOCATION_FIX_MILLIS = "location_fix_millis"

        /** After this, a phone GPS fix gives way to a newer fix from the watch itself. */
        const val PHONE_FIX_MAX_AGE_MILLIS = 24 * 60 * 60 * 1000L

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
            locationManual: Boolean? = null,
            locationFixMillis: Long? = null,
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
                locationManual = validLocation && locationManual == true,
                locationFixMillis = locationFixMillis.takeIf { validLocation },
            )
        }
    }
}
