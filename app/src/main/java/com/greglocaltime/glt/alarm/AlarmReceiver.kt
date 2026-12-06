package com.greglocaltime.glt.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.greglocaltime.glt.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The app's own alarm intents (not exported): ring, snooze, dismiss. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            ACTION_SNOOZE -> GltAlarm.snooze(app)
            ACTION_DISMISS -> GltAlarm.dismiss(app)
            ACTION_RING -> {
                val snooze = intent.getBooleanExtra(EXTRA_SNOOZE, false)
                runAsync { ring(app, snooze) }
            }
        }
    }

    private suspend fun ring(context: Context, snooze: Boolean) {
        val repository = SettingsRepository.create(context)
        val s = repository.settings.first()
        if (!s.alarmEnabled) return // switched off since it was set
        AlarmNotifications.ring(context, s)
        val now = System.currentTimeMillis()
        // A snooze doesn't move the daily alarm, which is already set for tomorrow.
        if (!snooze) repository.setAlarmLastRungMillis(now)
        GltAlarm.scheduleFromStore(context, now)
    }

    companion object {
        const val ACTION_RING = "com.greglocaltime.glt.alarm.RING"
        const val ACTION_SNOOZE = "com.greglocaltime.glt.alarm.SNOOZE"
        const val ACTION_DISMISS = "com.greglocaltime.glt.alarm.DISMISS"
        const val EXTRA_SNOOZE = "snooze"
    }
}

/**
 * Re-sets the alarm when the system forgets or moves it: reboot, app update, the clock being changed,
 * or "Alarms & reminders" being granted (switching from a possibly-late alarm to an exact one).
 */
class AlarmRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        runAsync { GltAlarm.scheduleFromStore(app) }
    }
}

/** Runs [block] off the main thread, keeping the receiver alive until it finishes. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}
