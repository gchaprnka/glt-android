package com.greglocaltime.glt.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.greglocaltime.glt.core.DailyOffset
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

    /** Changing location invalidates today's offset but keeps it as the anchor (as the web app does). */
    suspend fun setLocation(latitude: Double, longitude: Double, source: LocationSource) {
        dataStore.edit { p ->
            p[LATITUDE] = latitude
            p[LONGITUDE] = longitude
            p[SOURCE] = source.name
            p.remove(OFFSET_DAY)
        }
    }

    suspend fun setTargetSunsetMinutes(minutes: Int) {
        dataStore.edit { p ->
            p[TARGET] = minutes
            p.remove(OFFSET_DAY)
        }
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
        )
    }

    companion object {
        private val LATITUDE = doublePreferencesKey("latitude")
        private val LONGITUDE = doublePreferencesKey("longitude")
        private val SOURCE = stringPreferencesKey("location_source")
        private val TARGET = intPreferencesKey("target_sunset_minutes")
        private val OFFSET = doublePreferencesKey("offset_minutes")
        private val OFFSET_DAY = longPreferencesKey("offset_utc_epoch_day")

        fun create(context: Context) = SettingsRepository(context.applicationContext.gltDataStore)
    }
}
