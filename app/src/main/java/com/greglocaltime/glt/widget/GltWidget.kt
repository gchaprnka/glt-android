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
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.createBitmap
import com.greglocaltime.glt.MainActivity
import com.greglocaltime.glt.R
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.data.SettingsRepository
import com.greglocaltime.glt.core.dotted
import com.greglocaltime.glt.core.SkyState
import com.greglocaltime.glt.core.formatCoordinates
import com.greglocaltime.glt.core.formatMinutesOfDay
import com.greglocaltime.glt.core.gltMinutesOfDay
import com.greglocaltime.glt.core.gltTimeZoneId
import com.greglocaltime.glt.core.skyState
import com.greglocaltime.glt.core.zoneLabel
import java.time.ZoneId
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
 * 30-minute system update, on resize, when the app's settings change ([GltWidget.requestUpdate]),
 * and when the device time zone changes (the large layout labels the local clock with it).
 *
 * The layout adapts to the size (see [widgetShape]); [GltWideWidgetProvider] is the same widget
 * listed separately in the picker so it can start at 4×1.
 */
open class GltWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_TIMEZONE_CHANGED || intent.action == Intent.ACTION_TIME_CHANGED) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
            if (ids.isNotEmpty()) renderAsync(context, ids)
        }
    }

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

/** The "GLT wide" picker entry: same widget, 4×1 by default (res/xml/glt_widget_wide_info.xml). */
class GltWideWidgetProvider : GltWidgetProvider()

object GltWidget {

    /** Ask any placed widgets to redraw (e.g. after a settings change in the app). */
    fun requestUpdate(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        for (provider in PROVIDERS) {
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids.isEmpty()) continue
            context.sendBroadcast(
                Intent(context, provider)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            )
        }
    }

    private val PROVIDERS = listOf(GltWidgetProvider::class.java, GltWideWidgetProvider::class.java)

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
        val shape = widgetShape(widthDp, heightDp)

        val views = RemoteViews(context.packageName, shape.layoutRes)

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

        val timeDp = widgetTimeTextDp(shape, widthDp, heightDp)
        views.setTextViewTextSize(R.id.widget_time, TypedValue.COMPLEX_UNIT_DIP, timeDp)
        views.setTextViewTextSize(R.id.widget_meridiem, TypedValue.COMPLEX_UNIT_DIP, max(11f, timeDp * 0.32f))

        // Narrow widgets drop the "GLT ·" prefix and the region so nothing gets cut off.
        val target = formatMinutesOfDay(s.targetSunsetMinutes, use24Hour)
        val eyebrow =
            if (widgetUsesShortEyebrow(shape, widthDp)) context.getString(R.string.widget_eyebrow_short, target)
            else dotted(context.getString(R.string.brand_short), context.getString(R.string.widget_sunset_at, target))
        views.setTextViewText(R.id.widget_eyebrow, eyebrow.uppercase())
        val hostCategory = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY) ?: 0
        if (widgetShowsPlace(hostCategory)) {
            val place = s.displayPlaceName?.let {
                if (widgetUsesShortPlace(shape, widthDp)) it.substringBefore(", ") else it
            }
            views.setTextViewText(R.id.widget_place, place ?: formatCoordinates(s.latitude, s.longitude))
            views.setViewVisibility(R.id.widget_place, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_place, View.GONE) // lock screen: don't reveal location
        }

        if (shape == WidgetShape.LARGE) {
            // UTC (zone set in XML) and device-local clocks tick on their own; only formats and labels here.
            val (small12, small24) = smallClockFormats(s.use24HourClock)
            for (clockId in intArrayOf(R.id.widget_utc, R.id.widget_local)) {
                views.setCharSequence(clockId, "setFormat12Hour", small12)
                views.setCharSequence(clockId, "setFormat24Hour", small24)
            }
            views.setTextViewText(R.id.widget_local_label, zoneLabel(ZoneId.systemDefault()).uppercase())
            views.setTextViewText(R.id.widget_offset, context.getString(R.string.glt_offset_value, offset / 60))
        }

        // Sky bitmap, sized to the widget (capped) so it stays far below the RemoteViews bitmap limit.
        val scale = min(density, MAX_SKY_SIDE_PX / max(widthDp, heightDp).toFloat())
        val sky = skyState(gltMinutesOfDay(now, offset), s.targetSunsetMinutes)
        views.setImageViewBitmap(
            R.id.widget_sky,
            drawSky(
                widthPx = (widthDp * scale).toInt().coerceAtLeast(1),
                heightPx = (heightDp * scale).toInt().coerceAtLeast(1),
                sky = sky,
                horizonFraction = shape.horizonY,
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
    private fun drawSky(
        widthPx: Int,
        heightPx: Int,
        sky: SkyState,
        horizonFraction: Float,
        cornerPx: Float,
        dpPx: Float,
    ): Bitmap {
        val bitmap = createBitmap(widthPx, heightPx)
        val canvas = Canvas(bitmap)
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), cornerPx, cornerPx, Path.Direction.CW) })

        canvas.drawRect(0f, 0f, w, h, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h, OPAQUE or sky.topRgb, OPAQUE or sky.bottomRgb, Shader.TileMode.CLAMP)
        })

        val horizonY = h * horizonFraction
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
    private const val OPAQUE = 0xFF000000.toInt()
    private const val PAPER_35 = 0x59FBF4E8
    private const val GLOW = 0xFFF4B860.toInt()
    private const val GLOW_55 = 0x8CF4B860.toInt()
    private const val GLOW_40 = 0x66F4B860
    private const val GLOW_0 = 0x00F4B860
}
