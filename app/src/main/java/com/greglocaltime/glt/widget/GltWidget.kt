package com.greglocaltime.glt.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.text.format.DateFormat
import android.util.Log
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.core.graphics.createBitmap
import com.greglocaltime.glt.MainActivity
import com.greglocaltime.glt.R
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.data.SettingsRepository
import com.greglocaltime.glt.ui.HORIZON_Y
import com.greglocaltime.glt.ui.SkyState
import com.greglocaltime.glt.ui.formatCoordinates
import com.greglocaltime.glt.ui.formatMinutesOfDay
import com.greglocaltime.glt.ui.gltMinutesOfDay
import com.greglocaltime.glt.ui.skyState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * Home-screen widget. The launcher ticks the clock itself (TextClock in a "GMT±hh:mm" zone,
 * see [gltTimeZoneId]); this provider only redraws the sky and refreshes the offset, on the
 * 30-minute system update, on resize, and when the app's settings change ([GltWidget.requestUpdate]).
 */
class GltWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        renderAsync(context, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        renderAsync(context, intArrayOf(appWidgetId))
    }

    /** Short work (a DataStore read, the 9-day sunset fit, a small bitmap), well under goAsync's limit. */
    private fun renderAsync(context: Context, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                GltWidget.render(context.applicationContext, ids)
            } catch (e: Exception) {
                Log.w("GltWidget", "Widget update failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

object GltWidget {

    /** Ask any placed widgets to redraw (e.g. after a settings change in the app). */
    fun requestUpdate(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, GltWidgetProvider::class.java))
        if (ids.isEmpty()) return
        context.sendBroadcast(
            Intent(context, GltWidgetProvider::class.java)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
        )
    }

    internal suspend fun render(context: Context, ids: IntArray) {
        val repository = SettingsRepository.create(context)
        val now = System.currentTimeMillis()
        // Keep the offset current even if the app isn't opened (saved location; no GPS here).
        repository.refreshOffsetIfNeeded(repository.settings.first(), now)
        val settings = repository.settings.first()
        val manager = AppWidgetManager.getInstance(context)
        for (id in ids) {
            manager.updateAppWidget(id, buildViews(context, settings, now, manager.getAppWidgetOptions(id)))
        }
    }

    private fun buildViews(context: Context, s: GltSettings, now: Long, options: Bundle?): RemoteViews {
        val res = context.resources
        val density = res.displayMetrics.density
        // Portrait size: min width x max height (AppWidgetManager docs). 0 until the launcher reports it.
        val widthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)?.takeIf { it > 0 } ?: 150
        val heightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)?.takeIf { it > 0 } ?: 150
        val use24Hour = s.use24HourClock ?: DateFormat.is24HourFormat(context)
        val offset = s.offsetMinutes ?: 0.0

        val views = RemoteViews(context.packageName, R.layout.glt_widget)

        // Clock: a fixed-offset zone, so it ticks on its own.
        val zone = gltTimeZoneId(offset)
        val formats = widgetClockFormats(s.use24HourClock)
        for (clockId in intArrayOf(R.id.widget_time, R.id.widget_meridiem)) {
            views.setString(clockId, "setTimeZone", zone)
        }
        views.setCharSequence(R.id.widget_time, "setFormat12Hour", formats.time12)
        views.setCharSequence(R.id.widget_time, "setFormat24Hour", formats.time24)
        views.setCharSequence(R.id.widget_meridiem, "setFormat12Hour", formats.meridiem12)
        views.setCharSequence(R.id.widget_meridiem, "setFormat24Hour", formats.meridiem24)

        // Size the clock to the widget, like the app's clamp(): width-bound ("12:59" + AM/PM is ~3.5 em)
        // and height-bound (the area above the horizon also holds two small lines).
        val timeDp = min(widthDp * 0.85f / 3.5f, (heightDp * HORIZON_Y - 44f) / 1.15f).coerceIn(20f, 72f)
        views.setTextViewTextSize(R.id.widget_time, TypedValue.COMPLEX_UNIT_DIP, timeDp)
        views.setTextViewTextSize(R.id.widget_meridiem, TypedValue.COMPLEX_UNIT_DIP, max(11f, timeDp * 0.32f))

        // Narrow widgets (2 cells) drop the "GLT ·" prefix and the region so nothing gets cut off.
        val narrow = widthDp < NARROW_WIDTH_DP
        val target = formatMinutesOfDay(s.targetSunsetMinutes, use24Hour)
        views.setTextViewText(
            R.id.widget_eyebrow,
            context.getString(if (narrow) R.string.widget_eyebrow_short else R.string.widget_eyebrow, target)
                .uppercase(),
        )
        val place = s.displayPlaceName?.let { if (narrow) it.substringBefore(", ") else it }
        views.setTextViewText(R.id.widget_place, place ?: formatCoordinates(s.latitude, s.longitude))

        // Sky bitmap, sized to the widget (capped) so it stays far below the RemoteViews bitmap limit.
        val scale = min(density, MAX_SKY_SIDE_PX / max(widthDp, heightDp).toFloat())
        val sky = skyState(gltMinutesOfDay(now, offset), s.targetSunsetMinutes)
        views.setImageViewBitmap(
            R.id.widget_sky,
            drawSky(
                widthPx = (widthDp * scale).toInt().coerceAtLeast(1),
                heightPx = (heightDp * scale).toInt().coerceAtLeast(1),
                sky = sky,
                cornerPx = res.getDimension(R.dimen.glt_widget_corner_radius) / density * scale,
                dpPx = scale,
            ),
        )

        views.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        return views
    }

    /** Same picture as the app's SkyBackground, with the widget's rounded corners baked in. */
    private fun drawSky(widthPx: Int, heightPx: Int, sky: SkyState, cornerPx: Float, dpPx: Float): Bitmap {
        val bitmap = createBitmap(widthPx, heightPx)
        val canvas = Canvas(bitmap)
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), cornerPx, cornerPx, Path.Direction.CW) })

        canvas.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h, OPAQUE or sky.topRgb, OPAQUE or sky.bottomRgb, Shader.TileMode.CLAMP)
        })

        val horizonY = h * HORIZON_Y
        canvas.drawRect(0f, horizonY, w, horizonY + max(1f, dpPx), Paint().apply { color = PAPER_35 })

        val cx = w * sky.sunX
        val core = 7 * dpPx
        val glow = core + 30 * dpPx
        val alpha = (sky.sunAlpha * 255).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, horizonY, glow, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, horizonY, glow,
                intArrayOf(GLOW_55, GLOW_40, GLOW_0),
                floatArrayOf(0f, (core + 6 * dpPx) / glow, 1f),
                Shader.TileMode.CLAMP,
            )
            this.alpha = alpha
        })
        canvas.drawCircle(cx, horizonY, core, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GLOW
            this.alpha = alpha
        })
        return bitmap
    }

    private const val MAX_SKY_SIDE_PX = 720f
    private const val NARROW_WIDTH_DP = 200
    private const val OPAQUE = 0xFF000000.toInt()
    private const val PAPER_35 = 0x59FBF4E8
    private const val GLOW = 0xFFF4B860.toInt()
    private const val GLOW_55 = 0x8CF4B860.toInt()
    private const val GLOW_40 = 0x66F4B860
    private const val GLOW_0 = 0x00F4B860
}
