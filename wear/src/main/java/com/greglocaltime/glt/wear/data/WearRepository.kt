package com.greglocaltime.glt.wear.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.SyncedSettings
import com.greglocaltime.glt.core.recomputeOffsetIfNeeded
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * What the watch knows: the sunset target, clock format and location synced from the phone app
 * ([SyncedSettings]; defaults until a phone sends them). The watch's own location fix is used only
 * while the phone hasn't sent a location.
 */
data class WearState(
    val latitude: Double = DEFAULT_LATITUDE,
    val longitude: Double = DEFAULT_LONGITUDE,
    /** True once the watch has had its own location fix (Baltimore is the web app's default). */
    val fromDevice: Boolean = false,
    /** The location is the phone's; the watch's own fixes are ignored while this is true. */
    val fromPhone: Boolean = false,
    /** Last computed offset; kept across location/target changes as the branch anchor. */
    val offsetMinutes: Double? = null,
    /** UTC day [offsetMinutes] is valid for; null means "recompute now". */
    val offsetUtcEpochDay: Long? = null,
    val targetSunsetMinutes: Int = DEFAULT_TARGET,
    /** From the phone; null follows the watch's own 12/24 h setting. */
    val use24HourClock: Boolean? = null,
) {
    companion object {
        const val DEFAULT_LATITUDE = 39.29
        const val DEFAULT_LONGITUDE = -76.61
        val DEFAULT_TARGET = GltCalculator.DEFAULT_TARGET_SUNSET_MINUTES.toInt()
    }
}

private val Context.wearLocationStore: DataStore<Preferences> by preferencesDataStore(name = "glt_wear_location")

/** DataStore for [WearState]. Excluded from backup (res/xml), like the phone's location file. */
class WearRepository(private val store: DataStore<Preferences>) {

    val state: Flow<WearState> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toState() }
        .distinctUntilChanged()

    /** The watch's own fix. Ignored while the phone's location is in use (checked atomically). */
    suspend fun setLocation(latitude: Double, longitude: Double) {
        store.edit { p ->
            if (p[FROM_PHONE] == true) return@edit
            p[FROM_DEVICE] = true
            p.moveTo(latitude, longitude)
        }
    }

    /**
     * The phone's settings. As on the phone, a new target makes today's offset stale (it records
     * the target it was made for) but keeps it as the anchor. A phone location replaces the watch's
     * own; an item without one hands location back to the watch (it keeps the last coordinates
     * until its next fix).
     */
    suspend fun setSyncedSettings(settings: SyncedSettings) {
        store.edit { p ->
            p[TARGET] = settings.targetSunsetMinutes
            p[CLOCK_FORMAT] = settings.clockFormatCode
            val lat = settings.latitude
            val lon = settings.longitude
            if (lat != null && lon != null) {
                p[FROM_PHONE] = true
                p.moveTo(lat, lon)
            } else {
                p[FROM_PHONE] = false
            }
        }
    }

    /**
     * Same rule as the phone app: a new location invalidates today's offset; within the same
     * nominal zone the old offset stays as the branch anchor, across zones it's dropped.
     */
    private fun MutablePreferences.moveTo(latitude: Double, longitude: Double) {
        val p = this
        val oldLat = p[LATITUDE] ?: WearState.DEFAULT_LATITUDE
        val oldLon = p[LONGITUDE] ?: WearState.DEFAULT_LONGITUDE
        if (latitude == oldLat && longitude == oldLon) return
        if (GltCalculator.nominalZoneOffsetMinutes(oldLon) != GltCalculator.nominalZoneOffsetMinutes(longitude)) {
            p.remove(OFFSET)
        }
        p[LATITUDE] = latitude
        p[LONGITUDE] = longitude
        p.remove(OFFSET_DAY)
    }

    /** Computes and saves today's offset if missing or stale, and returns the up-to-date state. */
    suspend fun refreshOffsetIfNeeded(nowEpochMillis: Long): WearState {
        val s = state.first()
        val fresh = recomputeOffsetIfNeeded(
            nowEpochMillis = nowEpochMillis,
            latitude = s.latitude,
            longitude = s.longitude,
            targetSunsetMinutes = s.targetSunsetMinutes.toDouble(),
            previousOffsetMinutes = s.offsetMinutes,
            cachedForUtcEpochDay = s.offsetUtcEpochDay,
        ) ?: return s
        store.edit { p ->
            // Skip if the location or target changed while computing; the next refresh picks it up.
            if ((p[LATITUDE] ?: WearState.DEFAULT_LATITUDE) != s.latitude ||
                (p[LONGITUDE] ?: WearState.DEFAULT_LONGITUDE) != s.longitude ||
                (p[TARGET] ?: WearState.DEFAULT_TARGET) != s.targetSunsetMinutes
            ) return@edit
            p[OFFSET] = fresh.offsetMinutes
            p[OFFSET_DAY] = fresh.utcEpochDay
            p[OFFSET_TARGET] = s.targetSunsetMinutes
        }
        return state.first()
    }

    private fun Preferences.toState(): WearState {
        val target = this[TARGET] ?: WearState.DEFAULT_TARGET
        val synced = SyncedSettings.fromValues(target, this[CLOCK_FORMAT])
        return WearState(
            latitude = this[LATITUDE] ?: WearState.DEFAULT_LATITUDE,
            longitude = this[LONGITUDE] ?: WearState.DEFAULT_LONGITUDE,
            fromDevice = this[FROM_DEVICE] ?: false,
            fromPhone = this[FROM_PHONE] ?: false,
            offsetMinutes = this[OFFSET],
            // Only valid for the target it was computed for (offsets saved before sync existed
            // were made for the default target).
            offsetUtcEpochDay = this[OFFSET_DAY]?.takeIf { (this[OFFSET_TARGET] ?: WearState.DEFAULT_TARGET) == target },
            targetSunsetMinutes = target,
            use24HourClock = synced?.use24HourClock,
        )
    }

    companion object {
        private val LATITUDE = doublePreferencesKey("latitude")
        private val LONGITUDE = doublePreferencesKey("longitude")
        private val FROM_DEVICE = booleanPreferencesKey("from_device")
        private val FROM_PHONE = booleanPreferencesKey("from_phone")
        private val OFFSET = doublePreferencesKey("offset_minutes")
        private val OFFSET_DAY = longPreferencesKey("offset_utc_epoch_day")
        private val OFFSET_TARGET = intPreferencesKey("offset_target_minutes")
        // Synced from the phone.
        private val TARGET = intPreferencesKey("target_sunset_minutes")
        private val CLOCK_FORMAT = intPreferencesKey("clock_format")

        fun create(context: Context) = WearRepository(context.applicationContext.wearLocationStore)
    }
}
