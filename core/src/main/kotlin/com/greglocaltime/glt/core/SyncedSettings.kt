package com.greglocaltime.glt.core

/**
 * The phone settings the watch follows, sent over the Wearable Data Layer. Location is not synced:
 * the watch finds its own.
 */
data class SyncedSettings(
    val targetSunsetMinutes: Int = GltCalculator.DEFAULT_TARGET_SUNSET_MINUTES.toInt(),
    /** 24-hour (true) or 12-hour (false); null follows the device, as on the phone. */
    val use24HourClock: Boolean? = null,
) {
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

        const val CLOCK_DEVICE = 0
        const val CLOCK_12H = 12
        const val CLOCK_24H = 24

        /** From raw DataMap values; null if the target is missing or out of range (ignore the item). */
        fun fromValues(targetSunsetMinutes: Int?, clockFormatCode: Int?): SyncedSettings? {
            if (targetSunsetMinutes == null || targetSunsetMinutes !in 0 until 24 * 60) return null
            val use24 = when (clockFormatCode) {
                CLOCK_24H -> true
                CLOCK_12H -> false
                else -> null
            }
            return SyncedSettings(targetSunsetMinutes, use24)
        }
    }
}
