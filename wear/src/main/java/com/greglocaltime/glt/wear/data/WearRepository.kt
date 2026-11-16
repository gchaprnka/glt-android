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
 * ([SyncedSettings]; defaults until a phone sends them), and the watch's own location fixes.
 *
 * Location rule: a location entered by hand on the phone always wins. Otherwise the newest fix wins,
 * the phone's or the watch's; the watch only looks for its own fix once the phone's is over a day old
 * ([SyncedSettings.phoneLocationWins]), since the phone only updates when its app is opened.
 */
data class WearState(
    val latitude: Double = DEFAULT_LATITUDE,
    val longitude: Double = DEFAULT_LONGITUDE,
    /** True once the watch has had its own location fix (Baltimore is the web app's default). */
    val fromDevice: Boolean = false,
    /** The location is the phone's (see the class comment for when the watch's own fix replaces it). */
    val fromPhone: Boolean = false,
    /** About the phone's location, when [fromPhone]. */
    val phoneLocationManual: Boolean = false,
    val phoneLocationFixMillis: Long? = null,
    /** Last computed offset; kept across location/target changes as the branch anchor. */
    val offsetMinutes: Double? = null,
    /** UTC day [offsetMinutes] is valid for; null means "recompute now". */
    val offsetUtcEpochDay: Long? = null,
    val targetSunsetMinutes: Int = DEFAULT_TARGET,
    /** From the phone; null follows the watch's own 12/24 h setting. */
    val use24HourClock: Boolean? = null,
) {
    /** Whether the watch should look up its own location now. */
    fun needsOwnFix(nowMillis: Long): Boolean = !fromPhone ||
        !SyncedSettings(
            latitude = latitude,
            longitude = longitude,
            locationManual = phoneLocationManual,
            locationFixMillis = phoneLocationFixMillis,
        ).phoneLocationWins(nowMillis)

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

    /**
     * The watch's own fix, taken at [fixMillis]. Ignored if the phone's location was entered by hand
     * or is at least as new (checked atomically).
     */
    suspend fun setLocation(latitude: Double, longitude: Double, fixMillis: Long) {
        store.edit { p ->
            if (p[FROM_PHONE] == true) {
                if (p[PHONE_MANUAL] == true) return@edit
                val phoneFix = p[PHONE_FIX_MILLIS]
                if (phoneFix == null || phoneFix >= fixMillis) return@edit
            }
            p[FROM_PHONE] = false
            p[FROM_DEVICE] = true
            p[OWN_FIX_MILLIS] = fixMillis
            p.moveTo(latitude, longitude)
        }
    }

    /**
     * The phone's settings. As on the phone, a new target makes today's offset stale (it records
     * the target it was made for) but keeps it as the anchor. The phone's location replaces the
     * watch's own unless the watch's fix is newer (a manual phone location always replaces it).
     * An item without a location hands location back to the watch (it keeps the last coordinates
     * until its next fix).
     */
    suspend fun setSyncedSettings(settings: SyncedSettings) {
        store.edit { p ->
            p[TARGET] = settings.targetSunsetMinutes
            p[CLOCK_FORMAT] = settings.clockFormatCode
            val lat = settings.latitude
            val lon = settings.longitude
            if (lat == null || lon == null) {
                p[FROM_PHONE] = false
                return@edit
            }
            val ownFix = p[OWN_FIX_MILLIS].takeIf { p[FROM_DEVICE] == true }
            val phoneFix = settings.locationFixMillis
            val phoneIsNewer = settings.locationManual || ownFix == null || phoneFix == null || phoneFix > ownFix
            if (!phoneIsNewer) return@edit
            p[FROM_PHONE] = true
            p[PHONE_MANUAL] = settings.locationManual
            if (phoneFix != null) p[PHONE_FIX_MILLIS] = phoneFix else p.remove(PHONE_FIX_MILLIS)
            p.moveTo(lat, lon)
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
            phoneLocationManual = this[PHONE_MANUAL] ?: false,
            phoneLocationFixMillis = this[PHONE_FIX_MILLIS],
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
        private val PHONE_MANUAL = booleanPreferencesKey("phone_location_manual")
        private val PHONE_FIX_MILLIS = longPreferencesKey("phone_location_fix_millis")
        private val OWN_FIX_MILLIS = longPreferencesKey("own_fix_millis")
        private val OFFSET = doublePreferencesKey("offset_minutes")
        private val OFFSET_DAY = longPreferencesKey("offset_utc_epoch_day")
        private val OFFSET_TARGET = intPreferencesKey("offset_target_minutes")
        // Synced from the phone.
        private val TARGET = intPreferencesKey("target_sunset_minutes")
        private val CLOCK_FORMAT = intPreferencesKey("clock_format")

        fun create(context: Context) = WearRepository(context.applicationContext.wearLocationStore)
    }
}
