package com.greglocaltime.glt.map

import com.greglocaltime.glt.core.GltCalculator.Companion.jsRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** The public map on the website, and its privacy policy. */
object PublicMap {
    const val MAP_URL = "https://greglocaltime.com/map.html"
    const val PRIVACY_URL = "https://greglocaltime.com/privacy.html"

    /** At most one point an hour (privacy policy). */
    const val MIN_INTERVAL_MILLIS = 60 * 60 * 1000L

    /** 0.1° (~11 km), with the web app's `Math.round(x * 10) / 10`. */
    fun roundCoordinate(value: Double): Double = jsRound(value * 10) / 10

    fun isDue(nowMillis: Long, lastSharedMillis: Long?): Boolean =
        lastSharedMillis == null || nowMillis - lastSharedMillis >= MIN_INTERVAL_MILLIS ||
            nowMillis < lastSharedMillis // clock moved backwards: don't block sharing forever
}

/** Adds one anonymous point to the public map. Returns true if it was stored. */
fun interface MapPointUploader {
    suspend fun upload(roundedLatitude: Double, roundedLongitude: Double, epochMillis: Long): Boolean
}

/**
 * Same Firestore REST call as the web app's `logVisit` (no Firebase SDK). The project ID and API
 * key are the website's public client values; access is controlled by Firestore security rules.
 *
 * Per the privacy policy for the apps, only the rounded coordinates and the time are sent: no place
 * name, device ID or account. `city` is sent empty to keep the website's document shape, which the
 * map page reads.
 */
class FirestoreMapPointUploader(
    private val projectId: String = "greg-local-time",
    private val apiKey: String = "AIzaSyAy03xmndT-oMbxrBWoKgsiJc4W_HZmspI",
    private val timeoutMillis: Int = 10_000,
) : MapPointUploader {

    override suspend fun upload(roundedLatitude: Double, roundedLongitude: Double, epochMillis: Long): Boolean =
        withContext(Dispatchers.IO) {
            val url = URL(
                "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/visits?key=$apiKey",
            )
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = timeoutMillis
                connection.readTimeout = timeoutMillis
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use {
                    it.write(visitDocument(roundedLatitude, roundedLongitude, epochMillis).toByteArray())
                }
                connection.responseCode in 200..299
            } catch (_: IOException) {
                false // A failed ping must never affect the clock.
            } finally {
                connection.disconnect()
            }
        }
}

/** Firestore REST document body, as in the web app. */
internal fun visitDocument(lat: Double, lon: Double, epochMillis: Long): String =
    JSONObject().put(
        "fields",
        JSONObject()
            .put("lat", JSONObject().put("doubleValue", lat))
            .put("lon", JSONObject().put("doubleValue", lon))
            .put("city", JSONObject().put("stringValue", ""))
            .put("ts", JSONObject().put("timestampValue", Instant.ofEpochMilli(epochMillis).toString())),
    ).toString()
