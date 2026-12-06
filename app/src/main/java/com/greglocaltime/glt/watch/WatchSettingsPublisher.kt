package com.greglocaltime.glt.watch

import com.greglocaltime.glt.core.SyncedSettings

/**
 * Sends the settings the watch app follows (sunset target, clock format, location).
 * Each build flavor provides `watchSettingsPublisher(context)`: Play uses the Wear OS Data Layer
 * (Google Play services); F-Droid has no watch app and doesn't send anything.
 */
fun interface WatchSettingsPublisher {
    suspend fun publish(settings: SyncedSettings)
}
