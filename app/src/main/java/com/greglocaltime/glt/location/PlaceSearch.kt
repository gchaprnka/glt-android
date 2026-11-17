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

/** A place found by name. [name] is "Place, Region" like the reverse lookup; [country] tells same-named places apart. */
data class PlaceResult(
    val name: String,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
)

/** Finds places by name. */
fun interface PlaceSearch {
    /** Matches, best first (empty: nothing found), or null if the search couldn't run (offline, no backend). */
    suspend fun search(query: String): List<PlaceResult>?
}

/**
 * Android's platform [Geocoder], the same backend as [GeocoderPlaceNamer] (Google on most phones).
 * It receives the text typed in, not the device's location.
 */
class GeocoderPlaceSearch(
    context: Context,
    private val timeoutMillis: Long = 10_000,
    private val maxResults: Int = 5,
) : PlaceSearch {

    private val appContext = context.applicationContext

    override suspend fun search(query: String): List<PlaceResult>? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(appContext, Locale.getDefault())
        val addresses = withTimeoutOrNull(timeoutMillis) { addresses(geocoder, query) } ?: return null
        return addresses
            .mapNotNull {
                if (!it.hasLatitude() || !it.hasLongitude()) return@mapNotNull null
                placeResult(
                    place = it.locality ?: it.subAdminArea,
                    region = it.adminArea,
                    feature = it.featureName,
                    country = it.countryName,
                    latitude = it.latitude,
                    longitude = it.longitude,
                )
            }
            .distinctBy { it.name to it.country }
    }

    private suspend fun addresses(geocoder: Geocoder, query: String): List<Address>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocationName(query, maxResults, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses)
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
                    geocoder.getFromLocationName(query, maxResults).orEmpty()
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
}

/**
 * One geocoder match as a [PlaceResult]: "Place, Region" when there's a town or district (as for
 * GPS locations), otherwise the feature's own name (a landmark, or a region or country searched
 * for directly). Null if out of range or nameless.
 */
internal fun placeResult(
    place: String?,
    region: String?,
    feature: String?,
    country: String?,
    latitude: Double,
    longitude: Double,
): PlaceResult? {
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    val countryName = country?.trim()?.takeIf { it.isNotEmpty() }
    val name = formatPlaceName(place, region)
        ?: formatPlaceName(feature, region)
        ?: region?.trim()?.takeIf { it.isNotEmpty() }
        ?: countryName
        ?: return null
    return PlaceResult(name, countryName?.takeIf { it != name }, latitude, longitude)
}
