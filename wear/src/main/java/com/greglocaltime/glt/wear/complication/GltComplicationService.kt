package com.greglocaltime.glt.wear.complication

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.text.format.DateFormat
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.TimeFormatComplicationText
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.greglocaltime.glt.core.dotted
import com.greglocaltime.glt.core.formatMinutesOfDay
import com.greglocaltime.glt.core.gltTimeZoneId
import com.greglocaltime.glt.wear.R
import com.greglocaltime.glt.wear.WearActivity
import com.greglocaltime.glt.wear.data.WearRepository
import android.icu.util.TimeZone

/**
 * GLT for watch faces. The text is a [TimeFormatComplicationText] in a "GMT±hh:mm" zone
 * ([gltTimeZoneId]), so the watch face renders the ticking GLT time itself; this service only runs
 * hourly (manifest) or when the app asks ([requestUpdate]) to pick up a new offset.
 */
class GltComplicationService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val state = WearRepository.create(this).refreshOffsetIfNeeded(System.currentTimeMillis())
        val offset = state.offsetMinutes ?: return null
        val use24Hour = state.use24HourClock ?: DateFormat.is24HourFormat(this)
        return build(request.complicationType, offset, state.targetSunsetMinutes, use24Hour)
    }

    /** Shown in the watch-face editor: GLT for Baltimore at the default target. */
    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        build(type, PREVIEW_OFFSET_MINUTES, targetMinutes = 20 * 60, use24Hour = DateFormat.is24HourFormat(this))

    private fun build(
        type: ComplicationType,
        offsetMinutes: Double,
        targetMinutes: Int,
        use24Hour: Boolean,
    ): ComplicationData? {
        val zone = TimeZone.getTimeZone(gltTimeZoneId(offsetMinutes))
        val title = PlainComplicationText.Builder(getString(R.string.complication_title)).build()
        val description = PlainComplicationText.Builder(getString(R.string.app_name)).build()
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_glt_sun)).build()
        return when (type) {
            ComplicationType.SHORT_TEXT ->
                ShortTextComplicationData.Builder(gltTime(if (use24Hour) "H:mm" else "h:mm", zone), description)
                    .setTitle(title)
                    .setMonochromaticImage(icon)
                    .setTapAction(openApp())
                    .build()
            ComplicationType.LONG_TEXT ->
                LongTextComplicationData.Builder(gltTime(if (use24Hour) "HH:mm" else "h:mm a", zone), description)
                    .setTitle(
                        PlainComplicationText.Builder(
                            dotted(
                                getString(R.string.brand_short),
                                getString(R.string.complication_sunset_at, formatMinutesOfDay(targetMinutes, use24Hour)),
                            ),
                        ).build(),
                    )
                    .setMonochromaticImage(icon)
                    .setTapAction(openApp())
                    .build()
            else -> null
        }
    }

    private fun gltTime(pattern: String, zone: TimeZone): ComplicationText =
        TimeFormatComplicationText.Builder(pattern).setTimeZone(zone).build()

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, WearActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val PREVIEW_OFFSET_MINUTES = -113.28

        /** Ask watch faces to re-request GLT (e.g. after a new location changed the offset). */
        fun requestUpdate(context: Context) {
            ComplicationDataSourceUpdateRequester
                .create(context, ComponentName(context, GltComplicationService::class.java))
                .requestUpdateAll()
        }
    }
}
