package com.greglocaltime.glt.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.greglocaltime.glt.R
import com.greglocaltime.glt.core.formatMinutesOfDay
import com.greglocaltime.glt.data.GltSettings

/**
 * The ringing alarm is a notification, with no foreground service: its channel plays the alarm sound
 * (on the alarm volume, through Do Not Disturb's alarm exception) and FLAG_INSISTENT loops it until
 * the alarm is snoozed or dismissed, or for [RING_TIMEOUT_MILLIS] at most. Its full-screen intent opens
 * [AlarmActivity] over the lock screen; while the phone is in use it shows as a heads-up instead.
 */
object AlarmNotifications {
    // A channel's sound can't change after it's created; a new sound needs a new id.
    private const val CHANNEL_ID = "glt_alarm_v1"
    private const val NOTIFICATION_ID = 1
    private const val RING_TIMEOUT_MILLIS = 10 * 60_000L
    private const val REQUEST_FULL_SCREEN = 10
    private const val REQUEST_SNOOZE = 11
    private const val REQUEST_DISMISS = 12

    @SuppressLint("MissingPermission") // checked by canRing
    fun ring(context: Context, s: GltSettings) {
        val manager = context.getSystemService(NotificationManager::class.java)
        ensureChannel(context, manager)
        val use24Hour = s.use24HourClock ?: DateFormat.is24HourFormat(context)
        val time = formatMinutesOfDay(s.alarmMinutes, use24Hour)
        val fullScreen = PendingIntent.getActivity(
            context, REQUEST_FULL_SCREEN,
            AlarmActivity.intent(context, time, s.alarmMinutes, s.targetSunsetMinutes),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(context.getString(R.string.alarm_notification_title))
            .setContentText(context.getString(R.string.alarm_time_glt, time))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(RING_TIMEOUT_MILLIS)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .addAction(0, context.getString(R.string.alarm_snooze), action(context, AlarmReceiver.ACTION_SNOOZE, REQUEST_SNOOZE))
            .addAction(0, context.getString(R.string.alarm_dismiss), action(context, AlarmReceiver.ACTION_DISMISS, REQUEST_DISMISS))
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        // Without notification permission nothing can ring; the main screen warns about that.
        if (!canRing(context)) return
        manager.notify(NOTIFICATION_ID, notification)
    }

    /** Android 13+ asks before an app may post notifications, and the user can turn them off anytime. */
    fun canRing(context: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Android 14+: showing over the lock screen is a separate permission the user can turn off. */
    fun canShowFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun stopRinging(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        AlarmActivity.finishIfShowing()
    }

    private fun ensureChannel(context: Context, manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.alarm_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.alarm_channel_description)
            setSound(
                sound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 400, 600, 400, 600, 1_200)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun action(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
