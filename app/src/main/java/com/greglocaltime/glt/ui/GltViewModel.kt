package com.greglocaltime.glt.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.greglocaltime.glt.alarm.GltAlarm
import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.SyncedSettings
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.data.LocationSource
import com.greglocaltime.glt.data.SettingsRepository
import com.greglocaltime.glt.location.DeviceLocationProvider
import com.greglocaltime.glt.location.GeocoderPlaceNamer
import com.greglocaltime.glt.location.GeocoderPlaceSearch
import com.greglocaltime.glt.location.PlaceResult
import com.greglocaltime.glt.location.PlaceSearch
import com.greglocaltime.glt.location.LocationProvider
import com.greglocaltime.glt.location.PlaceNamer
import com.greglocaltime.glt.map.FirestoreMapPointUploader
import com.greglocaltime.glt.map.MapPointUploader
import com.greglocaltime.glt.map.PublicMap
import com.greglocaltime.glt.watch.DataLayerWatchSettingsPublisher
import com.greglocaltime.glt.watch.WatchSettingsPublisher
import com.greglocaltime.glt.widget.GltWidget
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LocationStatus { IDLE, LOCATING, UPDATED, UNAVAILABLE, PERMISSION_DENIED }

/** Picking a location by name, in the settings sheet. */
sealed interface PlaceSearchState {
    data object Idle : PlaceSearchState
    data object Searching : PlaceSearchState
    data class Results(val query: String, val places: List<PlaceResult>) : PlaceSearchState
    /** Offline, or no geocoder on this device. */
    data object Failed : PlaceSearchState
}

data class GltUiState(
    val settings: GltSettings = GltSettings(),
    val locationStatus: LocationStatus = LocationStatus.IDLE,
    val placeSearch: PlaceSearchState = PlaceSearchState.Idle,
    /** False until the saved settings have been read; [settings] are only defaults before that. */
    val loaded: Boolean = false,
) {
    /** GLT offset from UTC in minutes, or null until the first one is computed. */
    val offsetMinutes: Double? get() = settings.offsetMinutes
}

class GltViewModel(
    private val repository: SettingsRepository,
    private val locationProvider: LocationProvider,
    private val placeNamer: PlaceNamer = PlaceNamer { _, _ -> null },
    private val mapUploader: MapPointUploader = MapPointUploader { _, _, _ -> false },
    private val clock: () -> Long = System::currentTimeMillis,
    private val dayCheckIntervalMillis: Long = 30_000,
    /** Called when anything the home-screen widget shows changes (location, target, offset, format, name). */
    private val onDisplayedSettingsChanged: () -> Unit = {},
    /** Sends the sunset target, clock format and (once it's not the default) location to the watch app. */
    private val watchPublisher: WatchSettingsPublisher = WatchSettingsPublisher {},
    /** Finds places by name, for picking a location without typing coordinates. */
    private val placeSearcher: PlaceSearch = PlaceSearch { null },
    /** Sets (or cancels) the system alarm for these settings. */
    private val alarmScheduler: (GltSettings) -> Unit = {},
) : ViewModel() {

    private val locationStatus = MutableStateFlow(LocationStatus.IDLE)
    private val placeSearch = MutableStateFlow<PlaceSearchState>(PlaceSearchState.Idle)
    private var locationJob: Job? = null
    private var shareJob: Job? = null
    private var searchJob: Job? = null

    val uiState: StateFlow<GltUiState> =
        combine(repository.settings, locationStatus, placeSearch) { s, status, search ->
            GltUiState(s, status, search, loaded = true)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, GltUiState())

    init {
        // Recompute once per UTC day, and immediately after a location/target change.
        viewModelScope.launch {
            combine(repository.settings, utcDays()) { settings, _ -> settings }.collect { s ->
                repository.refreshOffsetIfNeeded(s, clock())
            }
        }
        // Keep home-screen widgets in step with the app (skip the first value: nothing changed yet).
        viewModelScope.launch {
            repository.settings
                .map {
                    it.copy(
                        lastSharedMillis = null, shareOnMap = false, locationFixMillis = null,
                        alarmMinutes = 0, alarmEnabled = false, alarmLastRungMillis = null,
                    )
                }
                .distinctUntilChanged()
                .drop(1)
                .collect { onDisplayedSettingsChanged() }
        }
        // Keep the watch app in step: at start (catch-up) and whenever target, format or location change.
        viewModelScope.launch {
            repository.settings
                .map { it.toSyncedSettings() }
                .distinctUntilChanged()
                .collect { watchPublisher.publish(it) }
        }
        // Keep the system alarm in step with the alarm, location, target and offset (and set it at start).
        viewModelScope.launch {
            repository.settings
                .map { it.copy(placeName = null, lastSharedMillis = null, shareOnMap = false, locationFixMillis = null) }
                .distinctUntilChanged()
                .collect { alarmScheduler(it) }
        }
        // Look up a place name for each new GPS/manual location (once per location per session).
        viewModelScope.launch {
            val attempted = mutableSetOf<Pair<Double, Double>>()
            repository.settings.collect { s ->
                if (s.locationSource == LocationSource.DEFAULT || s.placeName != null) return@collect
                if (!attempted.add(s.latitude to s.longitude)) return@collect
                placeNamer.placeName(s.latitude, s.longitude)
                    ?.let { repository.savePlaceName(s.latitude, s.longitude, it) }
            }
        }
    }

    fun hasLocationPermission(): Boolean = locationProvider.hasPermission()

    /** The default (Baltimore) location isn't sent: the watch then uses its own. */
    private fun GltSettings.toSyncedSettings(): SyncedSettings {
        val hasLocation = locationSource != LocationSource.DEFAULT
        return SyncedSettings(
            targetSunsetMinutes,
            use24HourClock,
            latitude.takeIf { hasLocation },
            longitude.takeIf { hasLocation },
            locationManual = locationSource == LocationSource.MANUAL,
            locationFixMillis = locationFixMillis.takeIf { locationSource == LocationSource.GPS },
        )
    }

    /**
     * Look up the device location and use it for GLT.
     * Automatic lookups (app start) leave a manually entered location alone; user-initiated ones don't.
     */
    fun refreshLocation(userInitiated: Boolean) {
        if (locationJob?.isActive == true) return
        locationJob = viewModelScope.launch {
            if (!userInitiated && repository.settings.first().locationSource == LocationSource.MANUAL) return@launch
            if (!locationProvider.hasPermission()) {
                locationStatus.value = LocationStatus.PERMISSION_DENIED
                return@launch
            }
            locationStatus.value = LocationStatus.LOCATING
            val coords = locationProvider.currentLocation()
            if (coords == null) {
                locationStatus.value = LocationStatus.UNAVAILABLE
            } else {
                repository.setLocation(coords.latitude, coords.longitude, LocationSource.GPS, fixMillis = clock())
                locationStatus.value = LocationStatus.UPDATED
                shareOnMapIfDue()
            }
        }
    }

    /** Opt in/out of the public map. Opting in shares the current GPS location right away (if due). */
    fun setShareOnMap(share: Boolean) {
        viewModelScope.launch {
            repository.setShareOnMap(share)
            if (share) shareOnMapIfDue()
        }
    }

    /**
     * Privacy-policy rules: only if opted in, only GPS fixes (never manual or default locations),
     * coordinates rounded to 0.1°, at most once an hour. Failures are silent and retried next time.
     */
    private fun shareOnMapIfDue() {
        if (shareJob?.isActive == true) return
        shareJob = viewModelScope.launch {
            val s = repository.settings.first()
            val now = clock()
            if (!s.shareOnMap || s.locationSource != LocationSource.GPS) return@launch
            if (!PublicMap.isDue(now, s.lastSharedMillis)) return@launch
            val stored = mapUploader.upload(
                PublicMap.roundCoordinate(s.latitude),
                PublicMap.roundCoordinate(s.longitude),
                now,
            )
            if (stored) repository.setLastSharedMillis(now)
        }
    }

    /** Manually entered coordinates; cancels any GPS lookup in progress so it can't overwrite them. */
    fun setManualLocation(latitude: Double, longitude: Double) {
        require(GltSettings.isValidLatitude(latitude) && GltSettings.isValidLongitude(longitude))
        locationJob?.cancel()
        locationStatus.value = LocationStatus.IDLE
        viewModelScope.launch { repository.setLocation(latitude, longitude, LocationSource.MANUAL) }
    }

    /** Looks up places matching [query]; a newer search replaces one still running. */
    fun searchPlaces(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        placeSearch.value = PlaceSearchState.Searching
        searchJob = viewModelScope.launch {
            val places = placeSearcher.search(q)
            placeSearch.value = if (places == null) PlaceSearchState.Failed else PlaceSearchState.Results(q, places)
        }
    }

    /**
     * A place picked from the search results: a manual location (like typed coordinates: never
     * shared on the map, kept over automatic GPS), named as it was listed.
     */
    fun choosePlace(place: PlaceResult) {
        require(GltSettings.isValidLatitude(place.latitude) && GltSettings.isValidLongitude(place.longitude))
        clearPlaceSearch()
        locationJob?.cancel()
        locationStatus.value = LocationStatus.IDLE
        viewModelScope.launch {
            repository.setLocation(place.latitude, place.longitude, LocationSource.MANUAL, placeName = place.name)
        }
    }

    fun clearPlaceSearch() {
        searchJob?.cancel()
        placeSearch.value = PlaceSearchState.Idle
    }

    fun setTargetSunsetMinutes(minutes: Int) {
        require(minutes in 0 until GltSettings.MINUTES_PER_DAY)
        viewModelScope.launch { repository.setTargetSunsetMinutes(minutes) }
    }

    /** Sets the alarm time (GLT minutes after midnight) and switches it on. */
    fun setAlarm(minutes: Int) {
        require(minutes in 0 until GltSettings.MINUTES_PER_DAY)
        viewModelScope.launch { repository.setAlarm(minutes) }
    }

    fun setAlarmEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setAlarmEnabled(enabled) }
    }

    /** Sets the system alarm again, e.g. after "Alarms & reminders" was granted (exact instead of possibly late). */
    fun rescheduleAlarm() {
        viewModelScope.launch { alarmScheduler(repository.settings.first()) }
    }

    fun setUse24HourClock(use24Hour: Boolean) {
        viewModelScope.launch { repository.setUse24HourClock(use24Hour) }
    }

    fun onPermissionResult(granted: Boolean, userInitiated: Boolean) {
        if (granted) refreshLocation(userInitiated)
        else locationStatus.value = LocationStatus.PERMISSION_DENIED
    }

    private fun utcDays(): Flow<Long> = flow {
        while (true) {
            emit(GltCalculator.epochDayOf(clock()))
            delay(dayCheckIntervalMillis)
        }
    }.distinctUntilChanged()

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = requireNotNull(this[APPLICATION_KEY])
                GltViewModel(
                    repository = SettingsRepository.create(app),
                    locationProvider = DeviceLocationProvider(app),
                    placeNamer = GeocoderPlaceNamer(app),
                    placeSearcher = GeocoderPlaceSearch(app),
                    mapUploader = FirestoreMapPointUploader(),
                    onDisplayedSettingsChanged = { GltWidget.requestUpdate(app) },
                    watchPublisher = DataLayerWatchSettingsPublisher(app),
                    alarmScheduler = { GltAlarm.schedule(app, it) },
                )
            }
        }
    }
}
