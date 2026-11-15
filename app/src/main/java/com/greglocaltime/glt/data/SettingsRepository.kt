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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.gltDataStore: DataStore<Preferences> by preferencesDataStore(name = "glt_settings")

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<GltSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toSettings() }
        .distinctUntilChanged()

    /**
     * Changing location invalidates today's offset (re-saving the same coordinates only updates [source]). Within the same nominal zone (`round(lon/15)`)
     * the old offset stays as the branch anchor, as in the web app. Moving to a different zone drops
     * it, so the new offset is anchored on the new zone instead of landing ~24 h off
     * (e.g. Baltimore → Sydney giving -12.6 h rather than +11.4 h).
     */
    suspend fun setLocation(latitude: Double, longitude: Double, source: LocationSource) {
        require(GltSettings.isValidLatitude(latitude) && GltSettings.isValidLongitude(longitude)) {
            "Invalid location: $latitude, $longitude"
        }
        dataStore.edit { p ->
            p[SOURCE] = source.name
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

    suspend fun setTargetSunsetMinutes(minutes: Int) {
        require(minutes in 0 until GltSettings.MINUTES_PER_DAY) { "Target out of range: $minutes" }
        dataStore.edit { p ->
            if (p.toSettings().targetSunsetMinutes == minutes) return@edit
            p[TARGET] = minutes
            p.remove(OFFSET_DAY)
        }
    }

    /** Display-only; doesn't affect the offset. */
    suspend fun setUse24HourClock(use24Hour: Boolean) {
        dataStore.edit { it[CLOCK_24H] = use24Hour }
    }

    /**
     * Stores an offset computed from [basis]. Skipped if location or target changed while it was
     * being computed, so a stale result can't overwrite the invalidation.
     */
    suspend fun saveOffset(basis: GltSettings, offset: DailyOffset) {
        dataStore.edit { p ->
            val current = p.toSettings()
            if (current.latitude != basis.latitude ||
                current.longitude != basis.longitude ||
                current.targetSunsetMinutes != basis.targetSunsetMinutes
            ) return@edit
            p[OFFSET] = offset.offsetMinutes
            p[OFFSET_DAY] = offset.utcEpochDay
        }
    }

    private fun Preferences.toSettings(): GltSettings {
        val defaults = GltSettings()
        return GltSettings(
            latitude = this[LATITUDE] ?: defaults.latitude,
            longitude = this[LONGITUDE] ?: defaults.longitude,
            locationSource = this[SOURCE]
                ?.let { runCatching { LocationSource.valueOf(it) }.getOrNull() }
                ?: defaults.locationSource,
            targetSunsetMinutes = this[TARGET] ?: defaults.targetSunsetMinutes,
            offsetMinutes = this[OFFSET],
            offsetUtcEpochDay = this[OFFSET_DAY],
            use24HourClock = this[CLOCK_24H],
        )
    }

    companion object {
        private val LATITUDE = doublePreferencesKey("latitude")
        private val LONGITUDE = doublePreferencesKey("longitude")
        private val SOURCE = stringPreferencesKey("location_source")
        private val TARGET = intPreferencesKey("target_sunset_minutes")
        private val OFFSET = doublePreferencesKey("offset_minutes")
        private val OFFSET_DAY = longPreferencesKey("offset_utc_epoch_day")
        private val CLOCK_24H = booleanPreferencesKey("use_24_hour_clock")

        fun create(context: Context) = SettingsRepository(context.applicationContext.gltDataStore)
    }
}
