package com.greglocaltime.glt.location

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

data class Coordinates(val latitude: Double, val longitude: Double)

interface LocationProvider {
    fun hasPermission(): Boolean
    suspend fun currentLocation(): Coordinates?
}

/**
 * One-shot coarse location via the platform LocationManager (no Play services).
 * GLT only needs city-level accuracy, so coarse permission is enough.
 */
class DeviceLocationProvider(
    context: Context,
    private val timeoutMillis: Long = 10_000,
) : LocationProvider {

    private val appContext = context.applicationContext
    private val locationManager = appContext.getSystemService(LocationManager::class.java)

    override fun hasPermission(): Boolean = PERMISSIONS.any {
        ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Fresh fix if one arrives within [timeoutMillis], else the newest last-known fix, else null. */
    override suspend fun currentLocation(): Coordinates? {
        if (!hasPermission() || locationManager == null) return null
        val fresh = enabledProviders().firstNotNullOfOrNull { provider ->
            withTimeoutOrNull(timeoutMillis) { requestSingleFix(provider) }
        }
        return (fresh ?: lastKnownLocation())?.let { Coordinates(it.latitude, it.longitude) }
    }

    private fun enabledProviders(): List<String> =
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { runCatching { locationManager!!.isProviderEnabled(it) }.getOrDefault(false) }

    @Suppress("MissingPermission") // checked in currentLocation()
    private suspend fun requestSingleFix(provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    locationManager!!,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(appContext),
                ) { location -> if (cont.isActive) cont.resume(location) }
            } catch (_: SecurityException) {
                // e.g. GPS provider with coarse-only permission before Android 12.
                cont.resume(null)
            } catch (_: IllegalArgumentException) {
                cont.resume(null)
            }
        }

    @Suppress("MissingPermission") // checked in currentLocation()
    private fun lastKnownLocation(): Location? =
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { locationManager!!.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

    companion object {
        val PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )
    }
}
