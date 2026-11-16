package com.greglocaltime.glt.wear

import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.SyncedSettings
import com.greglocaltime.glt.wear.data.InMemoryPreferencesDataStore
import com.greglocaltime.glt.wear.data.WearRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WearViewModelTest {

    private val main = UnconfinedTestDispatcher()
    private val now = 1767268800000L // 2026-01-01T12:00Z
    private val repository = WearRepository(InMemoryPreferencesDataStore())
    private var complicationUpdates = 0

    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun newViewModel(phone: SyncedSettings? = null) = WearViewModel(
        repository = repository,
        location = null,
        clock = { now },
        onComplicationDataChanged = { complicationUpdates++ },
        fetchPhoneSettings = { phone },
    )

    @Test
    fun withoutPhoneUsesDefaults() {
        val vm = newViewModel()
        assertEquals(20 * 60, vm.uiState.value.state.targetSunsetMinutes)
        assertEquals(GltCalculator.epochDayOf(now), vm.uiState.value.state.offsetUtcEpochDay)
    }

    @Test
    fun appliesPhoneSettingsOnStartAndRecomputes() {
        val vm = newViewModel(SyncedSettings(19 * 60, true))
        val s = vm.uiState.value.state
        assertEquals(19 * 60, s.targetSunsetMinutes)
        assertEquals(true, s.use24HourClock)
        val expected = GltCalculator(targetSunsetMinutes = 19 * 60.0)
        // Offset recomputed today for the phone's target (anchored on the default-target one).
        assertEquals(GltCalculator.epochDayOf(now), s.offsetUtcEpochDay)
        assertEquals(
            expected.offsetMinutes(now, 39.29, -76.61, GltCalculator().offsetMinutes(now, 39.29, -76.61, null)),
            s.offsetMinutes!!,
            0.0,
        )
    }

    @Test
    fun usesPhoneLocationOnStart() {
        val vm = newViewModel(SyncedSettings(20 * 60, null, -33.87, 151.21))
        val s = vm.uiState.value.state
        assertEquals(-33.87, s.latitude, 0.0)
        assertEquals(true, s.fromPhone)
        assertEquals(GltCalculator.epochDayOf(now), s.offsetUtcEpochDay)
        assertEquals(
            GltCalculator().offsetMinutes(now, -33.87, 151.21, null),
            s.offsetMinutes!!,
            0.0,
        )
    }

    @Test
    fun formatOnlyChangeRefreshesComplication() {
        newViewModel()
        val before = complicationUpdates
        runBlocking { repository.setSyncedSettings(SyncedSettings(20 * 60, true)) }
        assertEquals(before + 1, complicationUpdates)
        assertEquals(true, runBlocking { repository.state.first() }.use24HourClock)
    }
}
