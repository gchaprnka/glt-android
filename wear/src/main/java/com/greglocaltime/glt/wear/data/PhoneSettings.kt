package com.greglocaltime.glt.wear.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.greglocaltime.glt.core.SyncedSettings
import com.greglocaltime.glt.wear.complication.GltComplicationService
import com.greglocaltime.glt.wear.widget.GltWearWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/** Reading the phone app's [SyncedSettings] data item (the phone publishes it, see the app module). */
object PhoneSettings {

    private const val TAG = "GltPhoneSettings"

    fun decode(map: DataMap): SyncedSettings? = SyncedSettings.fromValues(
        targetSunsetMinutes = if (map.containsKey(SyncedSettings.KEY_TARGET)) map.getInt(SyncedSettings.KEY_TARGET) else null,
        clockFormatCode = if (map.containsKey(SyncedSettings.KEY_CLOCK_FORMAT)) map.getInt(SyncedSettings.KEY_CLOCK_FORMAT) else null,
        latitude = if (map.containsKey(SyncedSettings.KEY_LATITUDE)) map.getDouble(SyncedSettings.KEY_LATITUDE) else null,
        longitude = if (map.containsKey(SyncedSettings.KEY_LONGITUDE)) map.getDouble(SyncedSettings.KEY_LONGITUDE) else null,
        locationManual = map.getBoolean(SyncedSettings.KEY_LOCATION_MANUAL, false),
        locationFixMillis = if (map.containsKey(SyncedSettings.KEY_LOCATION_FIX_MILLIS)) {
            map.getLong(SyncedSettings.KEY_LOCATION_FIX_MILLIS)
        } else {
            null
        },
    )

    /**
     * The latest item from any connected phone, for when the app opens (the listener service may
     * have missed changes, e.g. on first install). Null without a phone or Play services.
     */
    suspend fun fetch(context: Context): SyncedSettings? = try {
        val uri = Uri.Builder().scheme("wear").path(SyncedSettings.PATH).build()
        val items = Wearable.getDataClient(context.applicationContext).getDataItems(uri).await()
        try {
            items.firstNotNullOfOrNull { decode(DataMapItem.fromDataItem(it).dataMap) }
        } finally {
            items.release()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG, "Phone settings unavailable: ${e.message}")
        null
    }

    /** Saves [settings], recomputes the offset for a new target, and refreshes watch faces and widgets. */
    suspend fun apply(context: Context, settings: SyncedSettings) {
        val repository = WearRepository.create(context)
        repository.setSyncedSettings(settings)
        repository.refreshOffsetIfNeeded(System.currentTimeMillis())
        GltComplicationService.requestUpdate(context)
        GltWearWidget.updateAll(context)
    }
}

/** Receives the phone's settings while the watch app isn't open (manifest filters the path). */
class PhoneSettingsListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val settings = dataEvents
            .filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == SyncedSettings.PATH }
            .lastNotNullOrNull { PhoneSettings.decode(DataMapItem.fromDataItem(it.dataItem).dataMap) }
            ?: return
        // Listener callbacks run on a background thread, so blocking here is fine.
        runBlocking { PhoneSettings.apply(this@PhoneSettingsListenerService, settings) }
    }

    private inline fun <T, R : Any> List<T>.lastNotNullOrNull(transform: (T) -> R?): R? =
        asReversed().firstNotNullOfOrNull(transform)
}
