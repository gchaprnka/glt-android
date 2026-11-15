package com.greglocaltime.glt.core

import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Greg Local Time core: a 1:1 port of the "Ported solar / GLT core" block in the
 * Greg-local-time web app (index.html). Pure Kotlin/JDK, no Android APIs.
 *
 * All times are minutes. Instants are epoch milliseconds (like a JS `Date`); only the
 * UTC calendar date of an instant affects the result.
 *
 * Stateless: the caller owns the "previous offset" and should feed back the value
 * returned for the prior day (the web app recomputes once per UTC day).
 *
 * @param targetSunsetMinutes GLT wall-clock time at which the sun should set (default 20:00).
 * @param halfWindowDays days on each side of the target date used for smoothing (default 4 → 9-day fit).
 */
class GltCalculator(
    val targetSunsetMinutes: Double = DEFAULT_TARGET_SUNSET_MINUTES,
    val halfWindowDays: Int = DEFAULT_HALF_WINDOW_DAYS,
) {

    /** NOAA sunset in minutes after 00:00 UTC of the instant's UTC date, or null if the sun doesn't set (or rise). */
    fun sunsetUtcMinutes(epochMillis: Long, latitude: Double, longitude: Double): Double? =
        sunsetForEpochDay(epochDayOf(epochMillis), latitude, longitude)

    /**
     * Least-squares line through the sunsets of the surrounding (2 × [halfWindowDays] + 1) days,
     * evaluated at the target day. Days without a sunset are skipped; with fewer than two
     * usable days it falls back to the unsmoothed sunset (which may be null).
     */
    fun smoothedSunsetUtcMinutes(epochMillis: Long, latitude: Double, longitude: Double): Double? {
        val centerDay = epochDayOf(epochMillis)
        var n = 0
        var sumX = 0.0
        var sumY = 0.0
        var sumXY = 0.0
        var sumXX = 0.0
        for (d in -halfWindowDays..halfWindowDays) {
            val m = sunsetForEpochDay(centerDay + d, latitude, longitude) ?: continue
            val x = d.toDouble()
            n++
            sumX += x
            sumY += m
            sumXY += x * m
            sumXX += x * x
        }
        if (n < 2) return sunsetForEpochDay(centerDay, latitude, longitude)
        val slope = (n * sumXY - sumX * sumY) / (n * sumXX - sumX * sumX)
        return (sumY - slope * sumX) / n
    }

    /**
     * GLT offset from UTC in minutes (GLT = UTC + offset) for the instant's UTC day.
     *
     * The offset is `target - smoothedSunset`, shifted by whole days onto the branch closest to
     * [previousOffsetMinutes]. With no previous offset the anchor is the nominal zone offset
     * `round(lon / 15) h`. If there is no sunset (polar day/night) the anchor is returned unchanged.
     */
    fun offsetMinutes(
        epochMillis: Long,
        latitude: Double,
        longitude: Double,
        previousOffsetMinutes: Double? = null,
    ): Double {
        val sunset = smoothedSunsetUtcMinutes(epochMillis, latitude, longitude)
        val anchor = previousOffsetMinutes ?: nominalZoneOffsetMinutes(longitude)
        if (sunset == null) return anchor
        val raw = targetSunsetMinutes - sunset
        val k = jsRound((anchor - raw) / MINUTES_PER_DAY)
        return raw + k * MINUTES_PER_DAY
    }

    private fun sunsetForEpochDay(epochDay: Long, latitude: Double, longitude: Double): Double? {
        // NOAA general solar position, evaluated at 12:00 UTC of the day.
        val doy = LocalDate.ofEpochDay(epochDay).dayOfYear
        val gamma = (2 * PI / 365) * (doy - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) -
            0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma))
        val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) -
            0.006758 * cos(2 * gamma) + 0.000907 * sin(2 * gamma) -
            0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)

        val zenith = 90.833 * RAD
        val latRad = latitude * RAD
        val cosHA = (cos(zenith) / (cos(latRad) * cos(decl))) - tan(latRad) * tan(decl)
        if (cosHA > 1 || cosHA < -1) return null
        val ha0Deg = acos(cosHA) * DEG
        val solarNoonUtc = 720 - 4 * longitude - eqTime
        return solarNoonUtc + 4 * ha0Deg
    }

    companion object {
        const val DEFAULT_TARGET_SUNSET_MINUTES = 20.0 * 60
        const val DEFAULT_HALF_WINDOW_DAYS = 4
        const val MINUTES_PER_DAY = 1440.0

        private const val MILLIS_PER_DAY = 86_400_000L
        private const val RAD = PI / 180
        private const val DEG = 180 / PI

        internal fun epochDayOf(epochMillis: Long): Long = Math.floorDiv(epochMillis, MILLIS_PER_DAY)

        /** Whole-hour "solar zone" offset for a longitude: `round(lon / 15)` hours, in minutes. */
        fun nominalZoneOffsetMinutes(longitude: Double): Double = jsRound(longitude / 15) * 60

        /** JavaScript `Math.round` semantics: halves round toward +∞ (e.g. -2.5 → -2). */
        internal fun jsRound(x: Double): Double {
            val f = floor(x)
            return if (x - f >= 0.5) f + 1 else f
        }
    }
}
