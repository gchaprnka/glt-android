package com.greglocaltime.glt.wear.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.SyncedSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InMemoryPreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val mutex = Mutex()
    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock { transform(state.value).also { state.value = it } }
}

class WearRepositoryTest {

    private val now = 1767268800000L // 2026-01-01T12:00Z
    private val repository = WearRepository(InMemoryPreferencesDataStore())
    private fun state() = runBlocking { repository.state.first() }
    private fun offset(lat: Double, lon: Double, prev: Double?, target: Int) =
        GltCalculator(targetSunsetMinutes = target.toDouble()).offsetMinutes(now, lat, lon, prev)

    @Test
    fun defaultsUntilThePhoneSendsSettings() {
        val s = state()
        assertEquals(20 * 60, s.targetSunsetMinutes)
        assertNull(s.use24HourClock)
    }

    @Test
    fun storesSyncedSettings() = runBlocking {
        repository.setSyncedSettings(SyncedSettings(19 * 60 + 30, true))
        assertEquals(19 * 60 + 30, state().targetSunsetMinutes)
        assertEquals(true, state().use24HourClock)
        repository.setSyncedSettings(SyncedSettings(19 * 60 + 30, false))
        assertEquals(false, state().use24HourClock)
        repository.setSyncedSettings(SyncedSettings(19 * 60 + 30, null))
        assertNull(state().use24HourClock)
    }

    @Test
    fun newTargetRecomputesTodaysOffsetWithOldOneAsAnchor() = runBlocking {
        val first = repository.refreshOffsetIfNeeded(now).offsetMinutes!!
        assertEquals(offset(39.29, -76.61, null, 20 * 60), first, 0.0)

        repository.setSyncedSettings(SyncedSettings(19 * 60, null))
        assertNull("stale after a target change", state().offsetUtcEpochDay)
        assertEquals("kept as anchor", first, state().offsetMinutes!!, 0.0)

        val second = repository.refreshOffsetIfNeeded(now)
        assertEquals(offset(39.29, -76.61, first, 19 * 60), second.offsetMinutes!!, 0.0)
        assertEquals(first - 60, second.offsetMinutes, 0.01)
        assertEquals(GltCalculator.epochDayOf(now), second.offsetUtcEpochDay)
    }

    @Test
    fun sameTargetOrFormatOnlyChangeKeepsTodaysOffset() = runBlocking {
        repository.refreshOffsetIfNeeded(now)
        val day = state().offsetUtcEpochDay
        repository.setSyncedSettings(SyncedSettings(20 * 60, true))
        assertEquals(day, state().offsetUtcEpochDay)
    }

    private val hour = 3_600_000L
    private fun phoneGps(lat: Double, lon: Double, at: Long) = SyncedSettings(20 * 60, null, lat, lon, locationFixMillis = at)

    @Test
    fun newerPhoneFixReplacesWatchFixAndOlderWatchFixIsIgnored() = runBlocking {
        repository.setLocation(51.5, -0.12, fixMillis = now - 2 * hour) // watch: London
        repository.setSyncedSettings(phoneGps(-33.87, 151.21, at = now - hour)) // phone: Sydney, newer
        assertEquals(-33.87, state().latitude, 0.0)
        assertEquals(true, state().fromPhone)
        assertEquals(false, state().needsOwnFix(now)) // phone fix is fresh: don't look

        repository.setLocation(51.5, -0.12, fixMillis = now - 3 * hour) // older watch fix
        assertEquals(-33.87, state().latitude, 0.0)
    }

    @Test
    fun stalePhoneFixGivesWayToNewerWatchFixAndStaysThatWay() = runBlocking {
        val phone = phoneGps(-33.87, 151.21, at = now - 30 * hour)
        repository.setSyncedSettings(phone)
        assertEquals(true, state().needsOwnFix(now)) // over a day old: look

        repository.setLocation(51.5, -0.12, fixMillis = now)
        assertEquals(51.5, state().latitude, 0.0)
        assertEquals(false, state().fromPhone)

        // The app re-reads the same (older) phone item at start: the watch's newer fix stays.
        repository.setSyncedSettings(phone)
        assertEquals(51.5, state().latitude, 0.0)
        // A newer phone fix takes over again.
        repository.setSyncedSettings(phoneGps(-35.28, 149.13, at = now + hour))
        assertEquals(-35.28, state().latitude, 0.0)
    }

    @Test
    fun manualPhoneLocationAlwaysWins() = runBlocking {
        repository.setLocation(51.5, -0.12, fixMillis = now)
        repository.setSyncedSettings(SyncedSettings(20 * 60, null, -33.87, 151.21, locationManual = true))
        assertEquals(-33.87, state().latitude, 0.0)
        assertEquals(false, state().needsOwnFix(now + 100 * hour))
        repository.setLocation(51.5, -0.12, fixMillis = now + 100 * hour)
        assertEquals(-33.87, state().latitude, 0.0)
    }

    @Test
    fun phoneLocationUsesTheReAnchorRule() = runBlocking {
        repository.refreshOffsetIfNeeded(now) // Baltimore
        repository.setSyncedSettings(SyncedSettings(20 * 60, null, -33.87, 151.21))
        assertNull("different zone: offset dropped", state().offsetMinutes)
        val s = repository.refreshOffsetIfNeeded(now)
        assertEquals(offset(-33.87, 151.21, null, 20 * 60), s.offsetMinutes!!, 0.0)

        // Same zone (Sydney → Canberra): old offset kept as anchor, today's invalidated.
        repository.setSyncedSettings(SyncedSettings(20 * 60, null, -35.28, 149.13))
        assertEquals(s.offsetMinutes, state().offsetMinutes!!, 0.0)
        assertNull(state().offsetUtcEpochDay)
    }

    @Test
    fun itemWithoutLocationHandsLocationBackToWatch() = runBlocking {
        repository.setSyncedSettings(SyncedSettings(20 * 60, null, -33.87, 151.21))
        repository.setSyncedSettings(SyncedSettings(20 * 60, null))
        assertEquals(false, state().fromPhone)
        assertEquals("keeps last coordinates until a fix", -33.87, state().latitude, 0.0)
        assertEquals(true, state().needsOwnFix(now))
        repository.setLocation(51.5, -0.12, fixMillis = now)
        assertEquals(51.5, state().latitude, 0.0)
    }

    @Test
    fun locationRulesStillApply() = runBlocking {
        repository.refreshOffsetIfNeeded(now)
        repository.setLocation(-33.87, 151.21, fixMillis = now)
        // Different nominal zone: offset dropped, recomputed on Sydney's own anchor.
        assertNull(state().offsetMinutes)
        val s = repository.refreshOffsetIfNeeded(now)
        assertEquals(offset(-33.87, 151.21, null, 20 * 60), s.offsetMinutes!!, 0.0)
    }
}
