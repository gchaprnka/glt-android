package com.greglocaltime.glt.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.greglocaltime.glt.R
import com.greglocaltime.glt.alarm.AlarmNotifications
import com.greglocaltime.glt.alarm.GltAlarm
import com.greglocaltime.glt.core.formatMinutesOfDay
import com.greglocaltime.glt.core.zoneLabel
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.ui.theme.Glow
import com.greglocaltime.glt.ui.theme.Paper
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.time.format.TextStyle as DateTextStyle

/** What's stopping the alarm from ringing properly, most serious first. */
private enum class AlarmProblem { NO_NOTIFICATIONS, NOT_EXACT, NO_FULL_SCREEN }

/**
 * The daily GLT alarm near the bottom of the main screen: time (tap to change) and an on/off switch,
 * then when it next rings in local time, or what permission it still needs.
 */
@SuppressLint("InlinedApi") // each settings page is only opened on the Android version that has it
@Composable
internal fun AlarmBar(
    settings: GltSettings,
    use24Hour: Boolean,
    nowMillis: Long,
    zone: ZoneId,
    onSetAlarm: (Int) -> Unit,
    onAlarmEnabled: (Boolean) -> Unit,
    onPermissionsChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    // Permissions can change in system settings while we're away: re-check (and re-set the alarm) on return.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPermissionsChanged()
        onPauseOrDispose {}
    }
    val problem = remember(resumes, settings.alarmEnabled) {
        if (preview || !settings.alarmEnabled) null else alarmProblem(context)
    }

    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    // Without "Alarms & reminders" Android may hold the alarm for up to an hour: ask right after notifications.
    fun askForExactIfNeeded() {
        if (!preview && !GltAlarm.canRingOnTime(context)) {
            openAppSetting(context, Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        resumes++
        if (granted) askForExactIfNeeded()
    }
    fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedForNotifications &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // Already asked once (Android won't ask again) or switched off for the app: system settings.
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }
    // Switching the alarm on is the moment to ask: without notifications it can't ring, and without
    // "Alarms & reminders" it can ring late.
    fun switchOn(action: () -> Unit) {
        action()
        if (preview) return
        if (!AlarmNotifications.canRing(context) && !askedForNotifications) askForNotifications()
        else askForExactIfNeeded()
    }

    var showPicker by rememberSaveable { mutableStateOf(false) }
    val enabled = settings.alarmEnabled

    Column(
        modifier = modifier.widthIn(max = 420.dp).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SkyPill {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Off: "Alarm". On: the alarm time. Either way, tap to set the time.
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.alarm_set_time)) {
                            showPicker = true
                        }
                        .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_alarm),
                        contentDescription = null,
                        tint = if (enabled) Glow else Paper,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        if (enabled) formatMinutesOfDay(settings.alarmMinutes, use24Hour)
                        else stringResource(R.string.alarm_label),
                        style = SkyText.copy(fontSize = 17.sp, letterSpacing = 0.04.em),
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { on -> if (on) switchOn { onAlarmEnabled(true) } else onAlarmEnabled(false) },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = Glow,
                        checkedThumbColor = Paper,
                        checkedBorderColor = Color.Transparent,
                        uncheckedTrackColor = Paper.copy(alpha = 0.3f),
                        uncheckedThumbColor = Paper,
                        uncheckedBorderColor = Color.Transparent,
                    ),
                )
            }
        }

        val status: String? = when (problem) {
            AlarmProblem.NO_NOTIFICATIONS -> stringResource(R.string.alarm_needs_notifications)
            AlarmProblem.NOT_EXACT -> stringResource(R.string.alarm_needs_exact)
            AlarmProblem.NO_FULL_SCREEN -> stringResource(R.string.alarm_needs_full_screen)
            null -> nextRingText(settings, use24Hour, nowMillis, zone)
        }
        if (status != null) {
            Text(
                status,
                style = SkyText.copy(
                    fontSize = 11.5.sp,
                    letterSpacing = 0.03.em,
                    color = if (problem != null) Glow else Muted,
                    textAlign = TextAlign.Center,
                    textDecoration = if (problem != null) TextDecoration.Underline else null,
                ),
                modifier = if (problem == null) Modifier else Modifier.clickable(role = Role.Button) {
                    when (problem) {
                        AlarmProblem.NO_NOTIFICATIONS -> askForNotifications()
                        AlarmProblem.NOT_EXACT -> openAppSetting(context, Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        AlarmProblem.NO_FULL_SCREEN -> openAppSetting(context, Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                    }
                },
            )
        }
    }

    if (showPicker) {
        MinutesPickerDialog(
            title = stringResource(R.string.alarm_set_time),
            initialMinutes = settings.alarmMinutes,
            use24Hour = use24Hour,
            onPicked = { minutes -> switchOn { onSetAlarm(minutes) } },
            onDismiss = { showPicker = false },
        )
    }
}

/** "Rings tomorrow at 6:54 AM, New York time": GLT drifts, so show the real time it'll ring. */
@Composable
private fun nextRingText(settings: GltSettings, use24Hour: Boolean, nowMillis: Long, zone: ZoneId): String? {
    // Recomputed once a minute (and on any settings change), not every second.
    val next = remember(settings, nowMillis / 60_000) { GltAlarm.nextRingMillis(settings, nowMillis) } ?: return null
    val ring = Instant.ofEpochMilli(next).atZone(zone)
    val time = formatMinutesOfDay(ring.hour * 60 + ring.minute, use24Hour)
    val place = zoneLabel(zone)
    return when (ChronoUnit.DAYS.between(Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate(), ring.toLocalDate())) {
        0L -> stringResource(R.string.alarm_rings_today, time, place)
        1L -> stringResource(R.string.alarm_rings_tomorrow, time, place)
        else -> stringResource(
            R.string.alarm_rings_on_day,
            ring.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.getDefault()), time, place,
        )
    }
}

private fun alarmProblem(context: Context): AlarmProblem? = when {
    !AlarmNotifications.canRing(context) -> AlarmProblem.NO_NOTIFICATIONS
    !GltAlarm.canRingOnTime(context) -> AlarmProblem.NOT_EXACT
    !AlarmNotifications.canShowFullScreen(context) -> AlarmProblem.NO_FULL_SCREEN
    else -> null
}

/** The system page for one of this app's special permissions ("Alarms & reminders", full-screen alerts). */
private fun openAppSetting(context: Context, action: String) {
    val intent = Intent(action, "package:${context.packageName}".toUri())
    runCatching { context.startActivity(intent) }
        .onFailure { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.data)) }
}
