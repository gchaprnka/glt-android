package com.greglocaltime.glt.core

/** A GLT offset and the UTC day (days since 1970-01-01) it was computed for. */
data class DailyOffset(val offsetMinutes: Double, val utcEpochDay: Long)

/**
 * Port of the web app's `recomputeOffsetIfNeeded`: the offset is computed once per UTC day.
 *
 * Returns null when [cachedForUtcEpochDay] is today and an offset already exists (nothing to do);
 * otherwise a fresh offset anchored on [previousOffsetMinutes]. To force a same-day recompute
 * after a location or target change, pass `cachedForUtcEpochDay = null` but keep the previous
 * offset, so the new value stays on the nearest branch.
 */
fun recomputeOffsetIfNeeded(
    nowEpochMillis: Long,
    latitude: Double,
    longitude: Double,
    targetSunsetMinutes: Double,
    previousOffsetMinutes: Double?,
    cachedForUtcEpochDay: Long?,
): DailyOffset? {
    val today = GltCalculator.epochDayOf(nowEpochMillis)
    if (previousOffsetMinutes != null && cachedForUtcEpochDay == today) return null
    val offset = GltCalculator(targetSunsetMinutes)
        .offsetMinutes(nowEpochMillis, latitude, longitude, previousOffsetMinutes)
    return DailyOffset(offset, today)
}
