package com.greglocaltime.glt.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.greglocaltime.glt.MainActivity
import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.nextGltAlarmMillis
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.data.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * The daily GLT alarm: rings when the GLT clock reads the alarm time, so its real time drifts a little
 * each day. Only the next ring is scheduled; each ring schedules the one after it. Rescheduled whenever
 * the alarm, location or target changes (from the app), and after a reboot, app update or clock change.
 */
object GltAlarm {
    const val SNOOZE_MILLIS = 10 * 60_000L

    /** After a ring, wait this long before looking for the next, so a reading repeated at UTC midnight can't ring twice. */
    private const val RING_GAP_MILLIS = 60 * 60_000L

    private const val REQUEST_RING = 1
    private const val REQUEST_SNOOZE = 2
    private const val REQUEST_SHOW = 3

    /** When the alarm next rings, or null if it's off. */
    fun nextRingMillis(s: GltSettings, nowMillis: Long): Long? {
        if (!s.alarmEnabled) return null
        val after = s.alarmLastRungMillis?.let { maxOf(nowMillis, it + RING_GAP_MILLIS) } ?: nowMillis
        // The app's offset if it's for the right day; else today's, anchored on it like the app would.
        val todayOffset = when {
            s.offsetMinutes == null -> null
            s.offsetUtcEpochDay == GltCalculator.epochDayOf(after) -> s.offsetMinutes
            else -> GltCalculator(s.targetSunsetMinutes.toDouble())
                .offsetMinutes(after, s.latitude, s.longitude, s.offsetMinutes)
        }
        return nextGltAlarmMillis(
            s.alarmMinutes, after, s.latitude, s.longitude, s.targetSunsetMinutes.toDouble(), todayOffset,
        )
    }

    /** Sets (or cancels) the system alarm for [s]. Turning the alarm off also stops a snooze or a ring. */
    fun schedule(context: Context, s: GltSettings, nowMillis: Long = System.currentTimeMillis()) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val ring = ringIntent(context, REQUEST_RING)
        val next = nextRingMillis(s, nowMillis)
        if (next == null) {
            alarms.cancel(ring)
            alarms.cancel(ringIntent(context, REQUEST_SNOOZE))
            AlarmNotifications.stopRinging(context)
            return
        }
        setAt(context, alarms, next, ring)
    }

    /** Reads the saved settings, brings today's offset up to date, and schedules. For receivers. */
    suspend fun scheduleFromStore(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val repository = SettingsRepository.create(context)
        repository.refreshOffsetIfNeeded(repository.settings.first(), nowMillis)
        schedule(context, repository.settings.first(), nowMillis)
    }

    fun snooze(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        AlarmNotifications.stopRinging(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        setAt(context, alarms, nowMillis + SNOOZE_MILLIS, ringIntent(context, REQUEST_SNOOZE, snooze = true))
    }

    fun dismiss(context: Context) {
        AlarmNotifications.stopRinging(context)
    }

    /** Exact alarms need "Alarms & reminders" on Android 12+; without it Android may hold the alarm for up to an hour. */
    fun canRingOnTime(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun setAt(context: Context, alarms: AlarmManager, atMillis: Long, operation: PendingIntent) {
        if (canRingOnTime(context)) {
            // An alarm clock: exact even in Doze, and shown as the next alarm in the status bar and lock screen.
            val show = PendingIntent.getActivity(
                context, REQUEST_SHOW,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, show), operation)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, operation)
        }
    }

    private fun ringIntent(context: Context, requestCode: Int, snooze: Boolean = false): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_RING)
                .putExtra(AlarmReceiver.EXTRA_SNOOZE, snooze),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
