package com.greglocaltime.glt.alarm

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.greglocaltime.glt.R
import com.greglocaltime.glt.core.skyState
import com.greglocaltime.glt.ui.SkyBackground
import com.greglocaltime.glt.ui.theme.GregLocalTimeTheme
import com.greglocaltime.glt.ui.theme.Ink
import com.greglocaltime.glt.ui.theme.Paper
import java.lang.ref.WeakReference

/** The ringing alarm, full screen and over the lock screen: the sky at the alarm time, Snooze and Dismiss. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        showing = WeakReference(this)
        val time = intent.getStringExtra(EXTRA_TIME).orEmpty()
        val minutes = intent.getIntExtra(EXTRA_MINUTES, 7 * 60)
        val target = intent.getIntExtra(EXTRA_TARGET, 20 * 60)
        setContent {
            GregLocalTimeTheme {
                AlarmContent(
                    time = time,
                    alarmMinutes = minutes,
                    targetMinutes = target,
                    onSnooze = { GltAlarm.snooze(applicationContext) },
                    onDismiss = { GltAlarm.dismiss(applicationContext) },
                )
            }
        }
    }

    override fun onDestroy() {
        if (showing?.get() === this) showing = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_TIME = "time"
        private const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_TARGET = "target"
        private var showing: WeakReference<AlarmActivity>? = null

        fun intent(context: Context, time: String, alarmMinutes: Int, targetMinutes: Int): Intent =
            Intent(context, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(EXTRA_TIME, time)
                .putExtra(EXTRA_MINUTES, alarmMinutes)
                .putExtra(EXTRA_TARGET, targetMinutes)

        /** Closes the alarm screen when the alarm stops some other way (notification action, timeout, switched off). */
        fun finishIfShowing() {
            showing?.get()?.finish()
        }
    }
}

private val AlarmText = TextStyle(
    fontFamily = FontFamily.Monospace,
    color = Paper,
    shadow = Shadow(color = Ink.copy(alpha = 0.45f), blurRadius = 10f),
)

@Composable
private fun AlarmContent(
    time: String,
    alarmMinutes: Int,
    targetMinutes: Int,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        SkyBackground(skyState(alarmMinutes.toDouble(), targetMinutes), Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.alarm_screen_eyebrow).uppercase(),
                style = AlarmText.copy(fontSize = 13.sp, letterSpacing = 0.16.em, color = Paper.copy(alpha = 0.75f)),
            )
            Text(
                time,
                style = AlarmText.copy(fontSize = 64.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.02).em),
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.weight(1.4f))
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Text(stringResource(R.string.alarm_dismiss), fontSize = 18.sp)
                }
                OutlinedButton(onClick = onSnooze, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Text(stringResource(R.string.alarm_snooze_minutes, (GltAlarm.SNOOZE_MILLIS / 60_000).toInt()), color = Paper)
                }
            }
        }
    }
}

@Preview(device = "id:pixel_8")
@Composable
private fun AlarmContentPreview() {
    GregLocalTimeTheme {
        AlarmContent("7:00 AM", 7 * 60, 20 * 60, onSnooze = {}, onDismiss = {})
    }
}
