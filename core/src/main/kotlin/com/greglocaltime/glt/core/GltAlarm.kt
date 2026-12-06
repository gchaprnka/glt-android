package com.greglocaltime.glt.core

/**
 * When the GLT clock next reads [alarmMinutes] (minutes after GLT midnight), strictly after [afterMillis].
 *
 * GLT is UTC plus a per-UTC-day offset, so the real time an alarm rings at drifts a little every day.
 * Each future UTC day's offset is chained from the one before, exactly as the app recomputes it
 * (anchored on the previous day), starting from [todayOffsetMinutes] (the app's saved offset for
 * [afterMillis]'s UTC day; null computes it fresh).
 *
 * At UTC midnight the offset steps by up to a couple of minutes. If the step jumps the clock forward
 * over the alarm time, the alarm rings at that midnight instead of being skipped for a day.
 */
fun nextGltAlarmMillis(
    alarmMinutes: Int,
    afterMillis: Long,
    latitude: Double,
    longitude: Double,
    targetSunsetMinutes: Double,
    todayOffsetMinutes: Double?,
): Long {
    require(alarmMinutes in 0 until MINUTES_PER_DAY) { "Alarm out of range: $alarmMinutes" }
    val calculator = GltCalculator(targetSunsetMinutes)
    val today = GltCalculator.epochDayOf(afterMillis)
    val alarmMillis = alarmMinutes * MILLIS_PER_MINUTE
    var previousShift: Long? = null
    var offset = todayOffsetMinutes ?: calculator.offsetMinutes(afterMillis, latitude, longitude)
    // Today plus two more days always contains the next reading; one more guards polar edge cases.
    for (day in today..today + 3) {
        if (day > today) offset = calculator.offsetMinutes(day * MILLIS_PER_DAY, latitude, longitude, offset)
        // Same rounding as the clock display (formatGltTime): GLT = UTC + truncated offset.
        val shift = (offset * MILLIS_PER_MINUTE).toLong()
        val start = day * MILLIS_PER_DAY
        val end = start + MILLIS_PER_DAY

        // Forward step at UTC midnight: readings in [before, after) never appear on the clock.
        if (previousShift != null && shift > previousShift && start > afterMillis) {
            val before = Math.floorMod(start + previousShift, MILLIS_PER_DAY)
            val skipped = shift - previousShift
            if (Math.floorMod(alarmMillis - before, MILLIS_PER_DAY) < skipped) return start
        }
        previousShift = shift

        // First instant in this day, after afterMillis, where (t + shift) mod day == alarm.
        val from = maxOf(start, afterMillis + 1)
        val t = from + Math.floorMod(alarmMillis - shift - from, MILLIS_PER_DAY)
        if (t < end) return t
    }
    error("No GLT alarm time found") // Unreachable: every UTC day passes through every reading or a step.
}

private const val MINUTES_PER_DAY = 1440
private const val MILLIS_PER_MINUTE = 60_000L
private const val MILLIS_PER_DAY = 86_400_000L
