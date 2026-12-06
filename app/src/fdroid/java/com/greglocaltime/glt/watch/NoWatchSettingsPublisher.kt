package com.greglocaltime.glt.watch

import android.content.Context

/** F-Droid build: no Google Play services, so no Wear OS sync; settings stay on the phone. */
@Suppress("UNUSED_PARAMETER")
fun watchSettingsPublisher(context: Context): WatchSettingsPublisher = WatchSettingsPublisher {}
