package com.greglocaltime.glt.ui

import com.greglocaltime.glt.core.DailyOffset
import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.SyncedSettings
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.data.LocationSource
import com.greglocaltime.glt.data.SettingsRepository
import com.greglocaltime.glt.location.Coordinates
import com.greglocaltime.glt.location.PlaceResult
import com.greglocaltime.glt.testing.FakeLocationProvider
import com.greglocaltime.glt.testing.FakeMapUploader
import com.greglocaltime.glt.testing.FakePlaceNamer
import com.greglocaltime.glt.testing.InMemoryPreferencesDataStore
import kotlinx.coroutines.CompletableDeferred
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
class GltViewModelTest {

    private val main = UnconfinedTestDispatcher()
    private val day = 86_400_000L
    private var now = 1767268800000L // 2026-01-01T12:00Z
    private val repository = SettingsRepository(InMemoryPreferencesDataStore(), InMemoryPreferencesDataStore())
    private val location = FakeLocationProvider()
    private val namer = FakePlaceNamer()
    private val map = FakeMapUploader()
    private var searchResults: List<PlaceResult>? = emptyList()
    private val searches = mutableListOf<String>()

    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    private var widgetUpdates = 0
    private val watchSent = mutableListOf<SyncedSettings>()
    private val alarmsSet = mutableListOf<GltSettings>()
    private fun newViewModel() = GltViewModel(
        repository, location, namer, map, clock = { now }, dayCheckIntervalMillis = 30_000,
        onDisplayedSettingsChanged = { widgetUpdates++ },
        watchPublisher = { watchSent += it },
        placeSearcher = { query -> searches += query; searchResults },
        alarmScheduler = { alarmsSet += it },
    )
    private fun settings(): GltSettings = runBlocking { repository.settings.first() }
    private fun offset(lat: Double, lon: Double, prev: Double?, target: Int = 20 * 60) =
        GltCalculator(targetSunsetMinutes = target.toDouble()).offsetMinutes(now, lat, lon, prev)
    private fun saveTodayOffset(value: Double) = runBlocking {
        repository.saveOffset(repository.settings.first(), DailyOffset(value, GltCalculator.epochDayOf(now)))
    }

    @Test
    fun sendsSettingsToWatchOnStartAndChangeOnly() {
        val vm = newViewModel()
        // Catch-up at start; the default location isn't sent.
        assertEquals(listOf(SyncedSettings(20 * 60, null)), watchSent)

        vm.setTargetSunsetMinutes(19 * 60 + 30)
        vm.setUse24HourClock(true)
        vm.setManualLocation(-33.87, 151.21)
        assertEquals(
            listOf(
                SyncedSettings(20 * 60, null),
                SyncedSettings(19 * 60 + 30, null),
                SyncedSettings(19 * 60 + 30, true),
                SyncedSettings(19 * 60 + 30, true, -33.87, 151.21, locationManual = true),
            ),
            watchSent,
        )
        // Offset and place-name updates (which followed the location change) aren't re-sent.
        assertEquals(4, watchSent.size)
    }

    @Test
    fun setAlarm_savesTimeAndSwitchesOn() {
        val vm = newViewModel()
        assertEquals(false, settings().alarmEnabled)
        assertEquals(GltSettings.DEFAULT_ALARM_MINUTES, settings().alarmMinutes)

        vm.setAlarm(6 * 60 + 45)
        assertEquals(6 * 60 + 45, settings().alarmMinutes)
        assertEquals(true, settings().alarmEnabled)

        vm.setAlarmEnabled(false)
        assertEquals(false, settings().alarmEnabled)
        assertEquals(6 * 60 + 45, settings().alarmMinutes) // the time is kept for next time
    }

    @Test
    fun setsTheSystemAlarmAtStartAndWhenItsInputsChange() {
        val vm = newViewModel()
        assertEquals(true, alarmsSet.isNotEmpty()) // at start, so a lost alarm is always restored
        assertEquals(settings().offsetMinutes, alarmsSet.last().offsetMinutes)

        alarmsSet.clear()
        vm.setAlarm(6 * 60)
        assertEquals(listOf(true to 6 * 60), alarmsSet.map { it.alarmEnabled to it.alarmMinutes })

        // Moving changes the offset, so the ring time: set again with the new location's offset.
        alarmsSet.clear()
        vm.setManualLocation(-33.87, 151.21)
        val last = alarmsSet.last()
        assertEquals(-33.87, last.latitude, 0.0)
        assertEquals(settings().offsetMinutes, last.offsetMinutes)

        // Things the alarm doesn't depend on don't re-set it.
        alarmsSet.clear()
        vm.setShareOnMap(true)
        runBlocking { repository.savePlaceName(-33.87, 151.21, "Sydney") }
        assertEquals(emptyList<GltSettings>(), alarmsSet)
    }

    @Test
    fun alarmChangesDontUpdateTheWidget() {
        val vm = newViewModel()
        val before = widgetUpdates
        vm.setAlarm(6 * 60)
        vm.setAlarmEnabled(false)
        assertEquals(before, widgetUpdates)
    }

    @Test
    fun sendsGpsLocationToWatch() {
        location.location = Coordinates(51.5, -0.12)
        val vm = newViewModel()
        vm.refreshLocation(userInitiated = false)
        assertEquals(SyncedSettings(20 * 60, null, 51.5, -0.12, locationFixMillis = now), watchSent.last())

        // A fresh fix of the same place still updates the fix time (so the watch knows it's fresh).
        now += 3_600_000
        vm.refreshLocation(userInitiated = false)
        assertEquals(now, watchSent.last().locationFixMillis)
        assertEquals(now, settings().locationFixMillis)
    }

    @Test
    fun computesAndPersistsOffsetForToday() {
        val vm = newViewModel()
        val s = settings()
        assertEquals(offset(39.29, -76.61, null), s.offsetMinutes!!, 0.0)
        assertEquals(GltCalculator.epochDayOf(now), s.offsetUtcEpochDay)
        assertEquals(s.offsetMinutes, vm.uiState.value.offsetMinutes)
        assertEquals(true, vm.uiState.value.loaded)
        assertEquals(false, GltUiState().loaded)
    }

    @Test
    fun doesNotRecomputeWithinSameDay() {
        runBlocking { repository.saveOffset(GltSettings(), DailyOffset(1234.0, GltCalculator.epochDayOf(now))) }
        newViewModel()
        now += 3_600_000
        main.scheduler.advanceTimeBy(60_000)
        assertEquals(1234.0, settings().offsetMinutes!!, 0.0)
    }

    @Test
    fun recomputesOnNewUtcDayAnchoredOnPrevious() {
        runBlocking { repository.saveOffset(GltSettings(), DailyOffset(1234.0, GltCalculator.epochDayOf(now))) }
        newViewModel()
        now += day
        main.scheduler.advanceTimeBy(30_001)
        val s = settings()
        assertEquals(GltCalculator.epochDayOf(now), s.offsetUtcEpochDay)
        assertEquals(offset(39.29, -76.61, 1234.0), s.offsetMinutes!!, 0.0)
    }

    @Test
    fun gpsLocationReplacesDefaultAndRecomputesSameDay() {
        val vm = newViewModel()
        location.location = Coordinates(-33.87, 151.21)
        vm.refreshLocation(userInitiated = false)

        val s = settings()
        assertEquals(LocationSource.GPS, s.locationSource)
        assertEquals(-33.87, s.latitude, 0.0)
        // Different nominal zone (-5 h -> +10 h): anchored on Sydney's zone, not Baltimore's offset.
        assertEquals(offset(-33.87, 151.21, null), s.offsetMinutes!!, 0.0)
        assertEquals(10.0 * 60, s.offsetMinutes, 720.0)
        assertEquals(LocationStatus.UPDATED, vm.uiState.value.locationStatus)
    }

    @Test
    fun sameZoneMoveKeepsPreviousOffsetAsAnchor() {
        runBlocking { repository.saveOffset(GltSettings(), DailyOffset(1234.0, GltCalculator.epochDayOf(now))) }
        val vm = newViewModel()
        location.location = Coordinates(38.90, -77.04) // Washington, DC: still the -5 h zone
        vm.refreshLocation(userInitiated = true)

        val s = settings()
        assertEquals(GltCalculator.epochDayOf(now), s.offsetUtcEpochDay)
        assertEquals(offset(38.90, -77.04, 1234.0), s.offsetMinutes!!, 0.0)
    }

    @Test
    fun automaticRefreshKeepsManualLocation_userRefreshOverrides() {
        runBlocking { repository.setLocation(51.51, -0.13, LocationSource.MANUAL) }
        val vm = newViewModel()
        location.location = Coordinates(-33.87, 151.21)

        vm.refreshLocation(userInitiated = false)
        assertEquals(0, location.requests)
        assertEquals(LocationSource.MANUAL, settings().locationSource)

        vm.refreshLocation(userInitiated = true)
        assertEquals(LocationSource.GPS, settings().locationSource)
    }

    @Test
    fun noPermission_reportsDeniedAndKeepsLocation() {
        location.permission = false
        val vm = newViewModel()
        vm.refreshLocation(userInitiated = true)
        assertEquals(LocationStatus.PERMISSION_DENIED, vm.uiState.value.locationStatus)
        assertEquals(LocationSource.DEFAULT, settings().locationSource)

        vm.onPermissionResult(granted = false, userInitiated = true)
        assertEquals(LocationStatus.PERMISSION_DENIED, vm.uiState.value.locationStatus)
    }

    @Test
    fun noFix_reportsUnavailable() {
        val vm = newViewModel()
        vm.refreshLocation(userInitiated = true)
        assertEquals(LocationStatus.UNAVAILABLE, vm.uiState.value.locationStatus)
        assertEquals(LocationSource.DEFAULT, settings().locationSource)
    }

    @Test
    fun manualLocationSetsSourceAndRecomputesSameDay() {
        saveTodayOffset(1234.0)
        val vm = newViewModel()
        vm.setManualLocation(38.90, -77.04)

        val s = settings()
        assertEquals(LocationSource.MANUAL, s.locationSource)
        assertEquals(38.90, s.latitude, 0.0)
        assertEquals(GltCalculator.epochDayOf(now), s.offsetUtcEpochDay)
        assertEquals(offset(38.90, -77.04, 1234.0), s.offsetMinutes!!, 0.0)
    }

    @Test
    fun manualLocationWinsOverInFlightGpsLookup() {
        val vm = newViewModel()
        val gps = CompletableDeferred<Coordinates?>()
        location.pending = gps
        vm.refreshLocation(userInitiated = true)
        assertEquals(LocationStatus.LOCATING, vm.uiState.value.locationStatus)

        vm.setManualLocation(51.51, -0.13)
        gps.complete(Coordinates(-33.87, 151.21))

        val s = settings()
        assertEquals(LocationSource.MANUAL, s.locationSource)
        assertEquals(51.51, s.latitude, 0.0)
        assertEquals(LocationStatus.IDLE, vm.uiState.value.locationStatus)
    }

    @Test
    fun sameCoordinatesOnlyChangeSource() {
        saveTodayOffset(1234.0)
        newViewModel().setManualLocation(GltSettings.DEFAULT_LATITUDE, GltSettings.DEFAULT_LONGITUDE)
        val s = settings()
        assertEquals(LocationSource.MANUAL, s.locationSource)
        assertEquals(1234.0, s.offsetMinutes!!, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun manualLocationRejectsOutOfRange() {
        newViewModel().setManualLocation(91.0, 0.0)
    }

    @Test
    fun targetChangeRecomputesSameDayAnchoredOnPrevious() {
        saveTodayOffset(1234.0)
        val vm = newViewModel()
        vm.setTargetSunsetMinutes(19 * 60)

        val s = settings()
        assertEquals(19 * 60, s.targetSunsetMinutes)
        assertEquals(GltCalculator.epochDayOf(now), s.offsetUtcEpochDay)
        assertEquals(offset(39.29, -76.61, 1234.0, target = 19 * 60), s.offsetMinutes!!, 0.0)
    }

    @Test
    fun unchangedTargetKeepsTodaysOffset() {
        saveTodayOffset(1234.0)
        newViewModel().setTargetSunsetMinutes(20 * 60)
        assertEquals(1234.0, settings().offsetMinutes!!, 0.0)
    }

    @Test
    fun clockFormatPersistsWithoutRecompute() {
        saveTodayOffset(1234.0)
        val vm = newViewModel()
        assertEquals(null, settings().use24HourClock)
        vm.setUse24HourClock(true)
        assertEquals(true, vm.uiState.value.settings.use24HourClock)
        assertEquals(1234.0, settings().offsetMinutes!!, 0.0)
    }

    // ---- Widget ----

    @Test
    fun widgetIsAskedToRedrawOnDisplayedChangesOnly() {
        saveTodayOffset(1234.0)
        val vm = newViewModel()
        assertEquals(0, widgetUpdates)

        vm.setUse24HourClock(true)
        assertEquals(1, widgetUpdates)

        // Map bookkeeping isn't shown on the widget.
        runBlocking { repository.setShareOnMap(true); repository.setLastSharedMillis(now) }
        assertEquals(1, widgetUpdates)

        // A new target changes the eyebrow and, after the recompute, the offset.
        vm.setTargetSunsetMinutes(19 * 60)
        assertEquals(true, widgetUpdates >= 2)
    }

    // ---- Place names ----

    @Test
    fun defaultLocation_usesFixedNameWithoutLookup() {
        newViewModel()
        assertEquals(0, namer.requests.size)
        assertEquals("Baltimore, MD", settings().displayPlaceName)
    }

    @Test
    fun newLocation_looksUpAndStoresName_oncePerLocation() {
        namer.name = "Sydney, New South Wales"
        val vm = newViewModel()
        vm.setManualLocation(-33.87, 151.21)
        assertEquals("Sydney, New South Wales", settings().placeName)
        assertEquals(listOf(-33.87 to 151.21), namer.requests)

        // Moving away drops the name (it belonged to the old coordinates).
        namer.name = null
        vm.setManualLocation(51.51, -0.13)
        assertEquals(null, settings().placeName)
        // A failed lookup isn't retried in the same session.
        vm.setTargetSunsetMinutes(19 * 60)
        assertEquals(2, namer.requests.size)
    }

    // ---- Picking a place by name ----

    private val sydney = PlaceResult("Sydney, New South Wales", "Australia", -33.87, 151.21)

    @Test
    fun searchShowsMatchesForTrimmedQuery() {
        searchResults = listOf(sydney)
        val vm = newViewModel()
        vm.searchPlaces("  sydney ")
        assertEquals(listOf("sydney"), searches)
        assertEquals(PlaceSearchState.Results("sydney", listOf(sydney)), vm.uiState.value.placeSearch)

        vm.searchPlaces("   ")
        assertEquals(1, searches.size)
    }

    @Test
    fun searchThatCannotRunReportsFailure() {
        searchResults = null
        val vm = newViewModel()
        vm.searchPlaces("sydney")
        assertEquals(PlaceSearchState.Failed, vm.uiState.value.placeSearch)
    }

    @Test
    fun choosingAPlaceRecomputesGltForThatPlace() {
        val baltimore = offset(GltSettings.DEFAULT_LATITUDE, GltSettings.DEFAULT_LONGITUDE, null)
        saveTodayOffset(baltimore)
        val boulder = PlaceResult("Boulder, Colorado", "United States", 40.01, -105.27)
        val vm = newViewModel()
        vm.choosePlace(boulder)

        val s = settings()
        assertEquals(offset(40.01, -105.27, null), s.offsetMinutes!!, 0.01)
        org.junit.Assert.assertTrue(
            "Boulder ${s.offsetMinutes} vs Baltimore $baltimore",
            kotlin.math.abs(s.offsetMinutes - baltimore) > 60,
        )
    }

    @Test
    fun choosingAPlaceSetsManualLocationWithItsNameAndNoLookup() {
        saveTodayOffset(1234.0)
        searchResults = listOf(sydney)
        val vm = newViewModel()
        vm.searchPlaces("sydney")
        vm.choosePlace(sydney)

        val s = settings()
        assertEquals(LocationSource.MANUAL, s.locationSource)
        assertEquals(-33.87, s.latitude, 0.0)
        assertEquals(151.21, s.longitude, 0.0)
        assertEquals("Sydney, New South Wales", s.displayPlaceName)
        assertEquals(0, namer.requests.size)
        assertEquals(GltCalculator.epochDayOf(now), s.offsetUtcEpochDay)
        assertEquals(PlaceSearchState.Idle, vm.uiState.value.placeSearch)
        // Like typed coordinates, a chosen place is never shared on the public map.
        runBlocking { repository.setShareOnMap(true) }
        vm.setShareOnMap(true)
        assertEquals(0, map.uploads.size)
    }

    @Test
    fun placeNameForOldCoordinatesIsNotSaved() = runBlocking {
        repository.setLocation(-33.87, 151.21, LocationSource.MANUAL)
        repository.setLocation(51.51, -0.13, LocationSource.MANUAL)
        repository.savePlaceName(-33.87, 151.21, "Sydney")
        assertEquals(null, repository.settings.first().placeName)
    }

    // ---- Public map ----

    @Test
    fun mapSharingIsOffByDefault() {
        location.location = Coordinates(-33.87, 151.21)
        newViewModel().refreshLocation(userInitiated = true)
        assertEquals(false, settings().shareOnMap)
        assertEquals(0, map.uploads.size)
    }

    @Test
    fun optedIn_gpsFixIsSharedRoundedAtMostHourly() {
        runBlocking { repository.setShareOnMap(true) }
        location.location = Coordinates(-33.8688, 151.2093)
        val vm = newViewModel()
        vm.refreshLocation(userInitiated = true)
        assertEquals(listOf(FakeMapUploader.Upload(-33.9, 151.2, now)), map.uploads)
        assertEquals(now, settings().lastSharedMillis)

        now += 59 * 60_000L
        vm.refreshLocation(userInitiated = true)
        assertEquals(1, map.uploads.size)

        now += 60_000L
        vm.refreshLocation(userInitiated = true)
        assertEquals(2, map.uploads.size)
    }

    @Test
    fun manualAndDefaultLocationsAreNeverShared() {
        val vm = newViewModel()
        vm.setShareOnMap(true) // default location: nothing to share
        vm.setManualLocation(-33.87, 151.21)
        vm.setShareOnMap(true)
        assertEquals(0, map.uploads.size)
    }

    @Test
    fun optingIn_sharesCurrentGpsLocation() {
        location.location = Coordinates(39.29, -76.61)
        val vm = newViewModel()
        vm.refreshLocation(userInitiated = true)
        assertEquals(0, map.uploads.size)
        vm.setShareOnMap(true)
        assertEquals(listOf(FakeMapUploader.Upload(39.3, -76.6, now)), map.uploads)
    }

    @Test
    fun failedUploadIsNotRecorded_retriedNextFix() {
        runBlocking { repository.setShareOnMap(true) }
        map.succeed = false
        location.location = Coordinates(-33.87, 151.21)
        val vm = newViewModel()
        vm.refreshLocation(userInitiated = true)
        assertEquals(null, settings().lastSharedMillis)
        map.succeed = true
        vm.refreshLocation(userInitiated = true)
        assertEquals(2, map.uploads.size)
        assertEquals(now, settings().lastSharedMillis)
    }

    @Test
    fun staleOffsetIsNotSavedOverLocationChange() = runBlocking {
        val basis = repository.settings.first()
        repository.setLocation(-33.87, 151.21, LocationSource.GPS)
        repository.saveOffset(basis, DailyOffset(42.0, 0))
        val s = repository.settings.first()
        assertEquals(null, s.offsetMinutes)
        assertEquals(null, s.offsetUtcEpochDay)
    }
}
