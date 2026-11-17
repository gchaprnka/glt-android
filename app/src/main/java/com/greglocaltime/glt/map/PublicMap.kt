package com.greglocaltime.glt.map

import com.greglocaltime.glt.core.GltCalculator.Companion.jsRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

private const val FIREBASE_PROJECT_ID = "greg-local-time"
private const val FIREBASE_API_KEY = "AIzaSyAy03xmndT-oMbxrBWoKgsiJc4W_HZmspI"

/** The public map (shown in the app, same data as the website's map.html), and the privacy policy. */
object PublicMap {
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
    private val projectId: String = FIREBASE_PROJECT_ID,
    private val apiKey: String = FIREBASE_API_KEY,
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

/** One point on the public map. [city] is empty for points from the apps (they send no place name). */
data class MapPoint(val latitude: Double, val longitude: Double, val city: String)

/** Reads the public map's points. */
fun interface MapPointLoader {
    /** All points. Throws [IOException] if they can't be loaded. */
    suspend fun load(): List<MapPoint>
}

/**
 * The map page's Firestore REST "list documents" call, paged. A field mask fetches only the fields
 * the map shows. Viewing sends nothing about the user, only the request itself.
 */
class FirestoreMapPointLoader(
    private val projectId: String = FIREBASE_PROJECT_ID,
    private val apiKey: String = FIREBASE_API_KEY,
    private val timeoutMillis: Int = 15_000,
) : MapPointLoader {

    override suspend fun load(): List<MapPoint> = withContext(Dispatchers.IO) {
        val points = ArrayList<MapPoint>()
        var pageToken: String? = null
        var pages = 0
        do {
            val page = try {
                parseVisitsPage(get(pageUrl(pageToken)))
            } catch (e: JSONException) {
                throw IOException("Unexpected response", e)
            }
            points += page.points
            pageToken = page.nextPageToken
        } while (pageToken != null && ++pages < MAX_PAGES)
        points
    }

    private fun pageUrl(pageToken: String?): String = buildString {
        append("https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/visits")
        append("?key=$apiKey&pageSize=$PAGE_SIZE")
        for (field in listOf("lat", "lon", "city")) append("&mask.fieldPaths=$field")
        if (pageToken != null) append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = timeoutMillis
            connection.readTimeout = timeoutMillis
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val PAGE_SIZE = 300
        /** 30,000 points; a safety stop, far above today's numbers. */
        const val MAX_PAGES = 100
    }
}

internal class VisitsPage(val points: List<MapPoint>, val nextPageToken: String?)

/** One page of Firestore REST documents, unwrapped like map.html's `parseDoc`. Skips unusable ones. */
internal fun parseVisitsPage(json: String): VisitsPage {
    val root = JSONObject(json)
    val documents = root.optJSONArray("documents")
    val points = buildList {
        for (i in 0 until (documents?.length() ?: 0)) {
            val fields = documents!!.optJSONObject(i)?.optJSONObject("fields") ?: continue
            val lat = fields.numberField("lat") ?: continue
            val lon = fields.numberField("lon") ?: continue
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            add(MapPoint(lat, lon, fields.optJSONObject("city")?.optString("stringValue").orEmpty()))
        }
    }
    return VisitsPage(points, root.optString("nextPageToken").takeIf { it.isNotEmpty() })
}

/** Firestore sends doubles as JSON numbers and integers as strings. */
private fun JSONObject.numberField(name: String): Double? {
    val value = optJSONObject(name) ?: return null
    val raw = value.opt("doubleValue") ?: value.opt("integerValue") ?: return null
    return raw.toString().toDoubleOrNull()?.takeIf { it.isFinite() }
}
