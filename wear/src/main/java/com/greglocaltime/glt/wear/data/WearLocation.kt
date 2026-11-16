package com.greglocaltime.glt.wear.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * One-shot coarse location on the watch, like the phone's DeviceLocationProvider. Watches often
 * have no network provider; "fused" (API 31+) uses the paired phone's location when it can.
 */
class WearLocation(context: Context, private val timeoutMillis: Long = 15_000) {

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(LocationManager::class.java)

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** A fresh fix within the timeout, else the newest last-known fix, else null. */
    suspend fun current(): Location? {
        if (!hasPermission() || manager == null) return null
        val providers = listOf(FUSED, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        val fresh = providers.firstNotNullOfOrNull { withTimeoutOrNull(timeoutMillis) { singleFix(it) } }
        return fresh ?: lastKnown(providers)
    }

    @Suppress("MissingPermission") // checked in current()
    private suspend fun singleFix(provider: String): Location? = suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(
                manager!!, provider, signal, ContextCompat.getMainExecutor(appContext),
            ) { if (cont.isActive) cont.resume(it) }
        } catch (_: SecurityException) {
            cont.resume(null)
        } catch (_: IllegalArgumentException) {
            cont.resume(null)
        }
    }

    @Suppress("MissingPermission") // checked in current()
    private fun lastKnown(providers: List<String>): Location? =
        (providers + LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { manager!!.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

    private companion object {
        const val FUSED = "fused" // LocationManager.FUSED_PROVIDER (API 31)
    }
}
