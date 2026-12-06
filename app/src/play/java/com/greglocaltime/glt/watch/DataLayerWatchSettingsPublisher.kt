package com.greglocaltime.glt.watch

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.greglocaltime.glt.core.SyncedSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Play build: settings go to the Wear OS app over the Data Layer. */
fun watchSettingsPublisher(context: Context): WatchSettingsPublisher = DataLayerWatchSettingsPublisher(context)

/**
 * Publishes [SyncedSettings] as a Data Layer item. The Data Layer keeps the latest item and
 * delivers it when a watch connects; putting an unchanged item is a no-op. Without a paired watch,
 * Wear OS app or Play services the call fails: that's normal, so it's only logged.
 */
class DataLayerWatchSettingsPublisher(context: Context) : WatchSettingsPublisher {

    private val dataClient = Wearable.getDataClient(context.applicationContext)

    override suspend fun publish(settings: SyncedSettings) {
        val request = PutDataMapRequest.create(SyncedSettings.PATH).apply {
            dataMap.putInt(SyncedSettings.KEY_TARGET, settings.targetSunsetMinutes)
            dataMap.putInt(SyncedSettings.KEY_CLOCK_FORMAT, settings.clockFormatCode)
            // Left out (not zero) while the phone is on the default location.
            settings.latitude?.let { dataMap.putDouble(SyncedSettings.KEY_LATITUDE, it) }
            settings.longitude?.let { dataMap.putDouble(SyncedSettings.KEY_LONGITUDE, it) }
            dataMap.putBoolean(SyncedSettings.KEY_LOCATION_MANUAL, settings.locationManual)
            settings.locationFixMillis?.let { dataMap.putLong(SyncedSettings.KEY_LOCATION_FIX_MILLIS, it) }
        }.asPutDataRequest().setUrgent()
        try {
            dataClient.putDataItem(request).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Watch sync unavailable: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "GltWatchSync"
    }
}
