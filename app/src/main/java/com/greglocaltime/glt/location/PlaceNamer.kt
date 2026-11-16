package com.greglocaltime.glt.location

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume

/** Reverse-geocodes coordinates to a short place name. Best effort: null on any failure. */
fun interface PlaceNamer {
    suspend fun placeName(latitude: Double, longitude: Double): String?
}

/**
 * Android's platform [Geocoder] (no Play services library). It sends the coordinates to the
 * device's geocoding backend (Google on most phones); the privacy policy says so. Like the web app's
 * BigDataCloud lookup, failures (offline, no backend) just leave the coordinates on their own.
 */
class GeocoderPlaceNamer(
    context: Context,
    private val timeoutMillis: Long = 10_000,
) : PlaceNamer {

    private val appContext = context.applicationContext

    override suspend fun placeName(latitude: Double, longitude: Double): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(appContext, Locale.getDefault())
        val address = withTimeoutOrNull(timeoutMillis) { firstAddress(geocoder, latitude, longitude) }
        return address?.let(::formatPlaceName)
    }

    private suspend fun firstAddress(geocoder: Geocoder, lat: Double, lon: Double): Address? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }

                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
            }
        } else {
            withContext(Dispatchers.IO) {
                try {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
}

/**
 * "Place, Region" like the web app's `reverseGeocode` (city or locality, then the state/province),
 * just the place when the region repeats it, or null when there's no place.
 */
internal fun formatPlaceName(address: Address): String? =
    formatPlaceName(
        place = address.locality ?: address.subAdminArea,
        region = address.adminArea,
    )

internal fun formatPlaceName(place: String?, region: String?): String? {
    val p = place?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val r = region?.trim()?.takeIf { it.isNotEmpty() && it != p }
    return if (r != null) "$p, $r" else p
}
