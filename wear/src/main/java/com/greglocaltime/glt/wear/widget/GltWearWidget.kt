package com.greglocaltime.glt.wear.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.icu.text.DecimalFormat
import android.text.format.DateFormat
import android.util.Log
import androidx.compose.remote.creation.compose.action.pendingIntentAction
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.padding
import androidx.compose.remote.creation.compose.state.RemoteTimeVariables
import androidx.compose.remote.creation.compose.state.RemoteString
import androidx.compose.remote.creation.compose.state.rc
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rf
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.remote.creation.compose.state.rsp
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetBrush
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.core.ContainerInfo
import androidx.glance.wear.core.WearWidgetParams
import androidx.glance.wear.verticalGradient
import androidx.wear.compose.remote.material3.RemoteText
import com.greglocaltime.glt.core.formatCoordinates
import com.greglocaltime.glt.core.formatMinutesOfDay
import com.greglocaltime.glt.wear.R
import com.greglocaltime.glt.wear.WearActivity
import com.greglocaltime.glt.wear.data.WearRepository
import com.greglocaltime.glt.wear.theme.Dusk
import com.greglocaltime.glt.wear.theme.Glow
import com.greglocaltime.glt.wear.theme.Ink
import com.greglocaltime.glt.wear.theme.Paper
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

@AssociateWithGlanceWearWidget(GltWearWidget::class)
class GltWearWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = GltWearWidget()
}

/** What the widget shows, computed in the app; the ticking time itself is computed by the host. */
data class GltWidgetModel(
    /** GLT offset rounded to whole minutes (like the complication), or null before the first one. */
    val offsetWholeMinutes: Int?,
    val eyebrow: String,
    val use24Hour: Boolean,
    val coordinates: String,
    val offsetText: String?,
    val isLarge: Boolean,
)

/**
 * GLT on the watch's widget surface. The document carries the GLT offset, and the time is a
 * Remote Compose expression over the host's clock (local minutes − UTC offset + GLT offset), so
 * it ticks every minute without the app running. The app only pushes a new document when the
 * offset, target, format or location changes ([updateAll]).
 */
class GltWearWidget : GlanceWearWidget() {

    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData {
        val state = WearRepository.create(context).refreshOffsetIfNeeded(System.currentTimeMillis())
        val use24Hour = state.use24HourClock ?: DateFormat.is24HourFormat(context)
        val model = GltWidgetModel(
            offsetWholeMinutes = state.offsetMinutes?.roundToInt(),
            eyebrow = context.getString(R.string.eyebrow, formatMinutesOfDay(state.targetSunsetMinutes, use24Hour)).uppercase(),
            use24Hour = use24Hour,
            coordinates = formatCoordinates(state.latitude, state.longitude),
            offsetText = state.offsetMinutes?.let { context.getString(R.string.offset_value, it / 60) },
            isLarge = params.containerType == ContainerInfo.CONTAINER_TYPE_LARGE,
        )
        return document(model)
    }

    companion object {
        private const val TAG = "GltWearWidget"

        fun document(model: GltWidgetModel): WearWidgetData = WearWidgetDocument(
            // Dusk over night: the app's after-sunset sky, static (the host can't recompute the sky).
            background = WearWidgetBrush.verticalGradient(listOf(Dusk.rc, Ink.rc)),
        ) {
            GltWidgetContent(model)
        }

        /** Push a new document to every placed widget (offset, target, format or location changed). */
        suspend fun updateAll(context: Context) {
            try {
                GltWearWidget().triggerUpdateAll(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            }
        }
    }
}

@RemoteComposable
@Composable
fun GltWidgetContent(model: GltWidgetModel) {
    val openApp = pendingIntentAction { ctx ->
        PendingIntent.getActivity(
            ctx,
            0,
            Intent(ctx, WearActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
    val muted = Paper.copy(alpha = 0.75f).rc
    RemoteColumn(
        modifier = RemoteModifier.fillMaxSize()
            .padding(if (model.isLarge) 10.rdp else 4.rdp)
            .clickable(openApp),
        verticalArrangement = RemoteArrangement.Center,
        horizontalAlignment = RemoteAlignment.CenterHorizontally,
    ) {
        RemoteText(text = model.eyebrow.rs, color = muted, fontSize = 11.rsp, maxLines = 1)
        val offset = model.offsetWholeMinutes
        RemoteRow(verticalAlignment = RemoteAlignment.Bottom) {
            if (offset == null) {
                RemoteText(text = "--:--".rs, color = Paper.rc, fontSize = 30.rsp)
            } else {
                val clock = gltClock(offset, model.use24Hour)
                RemoteText(
                    text = clock.time,
                    color = Paper.rc,
                    fontSize = (if (model.isLarge) 40 else 30).rsp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                clock.meridiem?.let {
                    RemoteText(
                        text = " ".rs + it,
                        color = muted,
                        fontSize = 13.rsp,
                        modifier = RemoteModifier.padding(bottom = 6.rdp),
                    )
                }
            }
        }
        if (model.isLarge) {
            RemoteText(text = model.coordinates.rs, color = muted, fontSize = 11.rsp, maxLines = 1)
            model.offsetText?.let { RemoteText(text = it.rs, color = Glow.rc, fontSize = 12.rsp) }
        }
    }
}

private class RemoteClock(val time: RemoteString, val meridiem: RemoteString?)

/**
 * GLT "h:mm" (+ AM/PM) or "HH:mm", evaluated by the host every minute: local minutes since
 * midnight minus the device's UTC offset gives UTC, plus the GLT offset gives GLT. A whole day is
 * added before the modulo so the sum is never negative.
 */
// Only public Remote Compose APIs (the Float-operand operators and RemoteContext ids are restricted).
private fun gltClock(offsetWholeMinutes: Int, use24Hour: Boolean): RemoteClock {
    val dayMinutes = 24 * 60
    val localMinutes = RemoteTimeVariables.minuteOfDay.toRemoteFloat()
    val utcOffsetMinutes = RemoteTimeVariables.utcOffsetSeconds.toRemoteFloat() / 60f.rf
    val offset = offsetWholeMinutes.mod(dayMinutes)
    val glt = (localMinutes - utcOffsetMinutes + (offset + 2f * dayMinutes).rf) % dayMinutes.toFloat().rf
    val minute = glt % 60f.rf
    val hour = (glt - minute) / 60f.rf
    val mm = minute.toRemoteString(DecimalFormat("00"))
    return if (use24Hour) {
        RemoteClock(hour.toRemoteString(DecimalFormat("00")) + ":".rs + mm, null)
    } else {
        val hour12 = (hour + 11f.rf) % 12f.rf + 1f.rf
        RemoteClock(
            hour12.toRemoteString(DecimalFormat("0")) + ":".rs + mm,
            hour.isLessThan(12f.rf).select("AM".rs, "PM".rs),
        )
    }
}
