package com.greglocaltime.glt.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.greglocaltime.glt.core.DailyOffset
import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.recomputeOffsetIfNeeded
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * Two files so Android backup can include preferences but not location (see res/xml backup rules):
 * - [LOCATION_STORE_NAME]: coordinates and everything derived from them (offset, place name,
 *   last map share). Excluded from backup; a new phone re-detects its location.
 * - [PREFS_STORE_NAME]: target sunset, clock format, map-sharing opt-in, alarm. Backed up.
 */
private const val LOCATION_STORE_NAME = "glt_location"
private const val PREFS_STORE_NAME = "glt_prefs"
private val Context.locationStore: DataStore<Preferences> by preferencesDataStore(name = LOCATION_STORE_NAME)
private val Context.prefsStore: DataStore<Preferences> by preferencesDataStore(name = PREFS_STORE_NAME)

class SettingsRepository(
    private val location: DataStore<Preferences>,
    private val prefs: DataStore<Preferences>,
) {

    val settings: Flow<GltSettings> =
        combine(location.data.orEmptyOnIo(), prefs.data.orEmptyOnIo(), ::toSettings).distinctUntilChanged()

    /**
     * Changing location invalidates today's offset (re-saving the same coordinates only updates [source]).
     * Within the same nominal zone (`round(lon/15)`) the old offset stays as the branch anchor, as in
     * the web app. Moving to a different zone drops it, so the new offset is anchored on the new zone
     * instead of landing ~24 h off (e.g. Baltimore → Sydney giving -12.6 h rather than +11.4 h).
     */
    suspend fun setLocation(
        latitude: Double,
        longitude: Double,
        source: LocationSource,
        /** When a GPS fix was taken; recorded even if the coordinates didn't change (still fresh). */
        fixMillis: Long? = null,
        /**
         * A name already known for these coordinates (a place picked by name), saved in the same edit
         * so no reverse lookup runs for them in between.
         */
        placeName: String? = null,
    ) {
        require(GltSettings.isValidLatitude(latitude) && GltSettings.isValidLongitude(longitude)) {
            "Invalid location: $latitude, $longitude"
        }
        location.edit { p ->
            p[SOURCE] = source.name
            if (fixMillis != null) p[FIX_MILLIS] = fixMillis else p.remove(FIX_MILLIS)
            if (placeName != null) {
                p[PLACE_NAME] = placeName
                p[PLACE_LATITUDE] = latitude
                p[PLACE_LONGITUDE] = longitude
            }
            val oldLatitude = p[LATITUDE] ?: GltSettings.DEFAULT_LATITUDE
            val oldLongitude = p[LONGITUDE] ?: GltSettings.DEFAULT_LONGITUDE
            if (latitude == oldLatitude && longitude == oldLongitude) return@edit
            if (GltCalculator.nominalZoneOffsetMinutes(oldLongitude) !=
                GltCalculator.nominalZoneOffsetMinutes(longitude)
            ) {
                p.remove(OFFSET)
            }
            p[LATITUDE] = latitude
            p[LONGITUDE] = longitude
            p.remove(OFFSET_DAY)
        }
    }

    /**
     * The saved offset records the target it was computed for, so changing the target here makes
     * it stale (see [toSettings]) without touching the location file. The old offset stays as the anchor.
     */
    suspend fun setTargetSunsetMinutes(minutes: Int) {
        require(minutes in 0 until GltSettings.MINUTES_PER_DAY) { "Target out of range: $minutes" }
        prefs.edit { it[TARGET] = minutes }
    }

    /** Display-only; doesn't affect the offset. */
    suspend fun setUse24HourClock(use24Hour: Boolean) {
        prefs.edit { it[CLOCK_24H] = use24Hour }
    }

    suspend fun setShareOnMap(share: Boolean) {
        prefs.edit { it[SHARE_ON_MAP] = share }
    }

    /** Sets the alarm time and switches it on. */
    suspend fun setAlarm(minutes: Int) {
        require(minutes in 0 until GltSettings.MINUTES_PER_DAY) { "Alarm out of range: $minutes" }
        prefs.edit {
            it[ALARM_MINUTES] = minutes
            it[ALARM_ENABLED] = true
        }
    }

    suspend fun setAlarmEnabled(enabled: Boolean) {
        prefs.edit { it[ALARM_ENABLED] = enabled }
    }

    suspend fun setAlarmLastRungMillis(millis: Long) {
        prefs.edit { it[ALARM_LAST_RUNG] = millis }
    }

    suspend fun setLastSharedMillis(millis: Long) {
        location.edit { it[LAST_SHARED] = millis }
    }

    /** Saves a place name for the given coordinates; ignored if the location has moved on since. */
    suspend fun savePlaceName(latitude: Double, longitude: Double, name: String) {
        location.edit { p ->
            if ((p[LATITUDE] ?: GltSettings.DEFAULT_LATITUDE) != latitude ||
                (p[LONGITUDE] ?: GltSettings.DEFAULT_LONGITUDE) != longitude
            ) return@edit
            p[PLACE_NAME] = name
            p[PLACE_LATITUDE] = latitude
            p[PLACE_LONGITUDE] = longitude
        }
    }

    /**
     * Stores an offset computed from [basis]. Skipped if location or target changed while it was
     * being computed, so a stale result can't overwrite the invalidation.
     */
    suspend fun saveOffset(basis: GltSettings, offset: DailyOffset) {
        location.edit { p ->
            val current = toSettings(p, prefs.data.orEmptyOnIo().first())
            if (current.latitude != basis.latitude ||
                current.longitude != basis.longitude ||
                current.targetSunsetMinutes != basis.targetSunsetMinutes
            ) return@edit
            p[OFFSET] = offset.offsetMinutes
            p[OFFSET_DAY] = offset.utcEpochDay
            p[OFFSET_TARGET] = basis.targetSunsetMinutes
        }
    }

    /**
     * Computes and saves today's offset for [basis] if it's missing or stale (once per UTC day,
     * or right after a location/target change). Shared by the app and the home-screen widget.
     */
    suspend fun refreshOffsetIfNeeded(basis: GltSettings, nowEpochMillis: Long) {
        recomputeOffsetIfNeeded(
            nowEpochMillis = nowEpochMillis,
            latitude = basis.latitude,
            longitude = basis.longitude,
            targetSunsetMinutes = basis.targetSunsetMinutes.toDouble(),
            previousOffsetMinutes = basis.offsetMinutes,
            cachedForUtcEpochDay = basis.offsetUtcEpochDay,
        )?.let { saveOffset(basis, it) }
    }

    private fun Flow<Preferences>.orEmptyOnIo(): Flow<Preferences> =
        catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

    private fun toSettings(loc: Preferences, pref: Preferences): GltSettings {
        val defaults = GltSettings()
        val latitude = loc[LATITUDE] ?: defaults.latitude
        val longitude = loc[LONGITUDE] ?: defaults.longitude
        val target = pref[TARGET] ?: defaults.targetSunsetMinutes
        return GltSettings(
            latitude = latitude,
            longitude = longitude,
            locationSource = loc[SOURCE]
                ?.let { runCatching { LocationSource.valueOf(it) }.getOrNull() }
                ?: defaults.locationSource,
            locationFixMillis = loc[FIX_MILLIS],
            targetSunsetMinutes = target,
            offsetMinutes = loc[OFFSET],
            // Only valid for the target it was computed for; otherwise recompute now.
            offsetUtcEpochDay = loc[OFFSET_DAY]?.takeIf { loc[OFFSET_TARGET] == target },
            use24HourClock = pref[CLOCK_24H],
            placeName = loc[PLACE_NAME]?.takeIf {
                loc[PLACE_LATITUDE] == latitude && loc[PLACE_LONGITUDE] == longitude
            },
            shareOnMap = pref[SHARE_ON_MAP] ?: false,
            lastSharedMillis = loc[LAST_SHARED],
            alarmMinutes = pref[ALARM_MINUTES] ?: defaults.alarmMinutes,
            alarmEnabled = pref[ALARM_ENABLED] ?: defaults.alarmEnabled,
            alarmLastRungMillis = pref[ALARM_LAST_RUNG],
        )
    }

    companion object {
        // Location file
        private val LATITUDE = doublePreferencesKey("latitude")
        private val LONGITUDE = doublePreferencesKey("longitude")
        private val SOURCE = stringPreferencesKey("location_source")
        private val FIX_MILLIS = longPreferencesKey("location_fix_millis")
        private val OFFSET = doublePreferencesKey("offset_minutes")
        private val OFFSET_DAY = longPreferencesKey("offset_utc_epoch_day")
        private val OFFSET_TARGET = intPreferencesKey("offset_target_minutes")
        private val PLACE_NAME = stringPreferencesKey("place_name")
        private val PLACE_LATITUDE = doublePreferencesKey("place_latitude")
        private val PLACE_LONGITUDE = doublePreferencesKey("place_longitude")
        private val LAST_SHARED = longPreferencesKey("last_shared_millis")

        // Prefs file
        private val TARGET = intPreferencesKey("target_sunset_minutes")
        private val CLOCK_24H = booleanPreferencesKey("use_24_hour_clock")
        private val SHARE_ON_MAP = booleanPreferencesKey("share_on_map")
        private val ALARM_MINUTES = intPreferencesKey("alarm_minutes")
        private val ALARM_ENABLED = booleanPreferencesKey("alarm_enabled")
        private val ALARM_LAST_RUNG = longPreferencesKey("alarm_last_rung_millis")

        fun create(context: Context): SettingsRepository {
            val app = context.applicationContext
            return SettingsRepository(app.locationStore, app.prefsStore)
        }
    }
}
