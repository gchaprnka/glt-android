package com.greglocaltime.glt.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.recomputeOffsetIfNeeded
import com.greglocaltime.glt.data.GltSettings
import com.greglocaltime.glt.data.LocationSource
import com.greglocaltime.glt.data.SettingsRepository
import com.greglocaltime.glt.location.DeviceLocationProvider
import com.greglocaltime.glt.location.LocationProvider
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

data class GltUiState(
    val settings: GltSettings = GltSettings(),
    val locationStatus: LocationStatus = LocationStatus.IDLE,
    /** False until the saved settings have been read; [settings] are only defaults before that. */
    val loaded: Boolean = false,
) {
    /** GLT offset from UTC in minutes, or null until the first one is computed. */
    val offsetMinutes: Double? get() = settings.offsetMinutes
}

class GltViewModel(
    private val repository: SettingsRepository,
    private val locationProvider: LocationProvider,
    private val clock: () -> Long = System::currentTimeMillis,
    private val dayCheckIntervalMillis: Long = 30_000,
) : ViewModel() {

    private val locationStatus = MutableStateFlow(LocationStatus.IDLE)
    private var locationJob: Job? = null

    val uiState: StateFlow<GltUiState> =
        combine(repository.settings, locationStatus) { s, status -> GltUiState(s, status, loaded = true) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, GltUiState())

    init {
        // Recompute once per UTC day, and immediately after a location/target change.
        viewModelScope.launch {
            combine(repository.settings, utcDays()) { settings, _ -> settings }.collect { s ->
                recomputeOffsetIfNeeded(
                    nowEpochMillis = clock(),
                    latitude = s.latitude,
                    longitude = s.longitude,
                    targetSunsetMinutes = s.targetSunsetMinutes.toDouble(),
                    previousOffsetMinutes = s.offsetMinutes,
                    cachedForUtcEpochDay = s.offsetUtcEpochDay,
                )?.let { repository.saveOffset(s, it) }
            }
        }
    }

    fun hasLocationPermission(): Boolean = locationProvider.hasPermission()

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
                repository.setLocation(coords.latitude, coords.longitude, LocationSource.GPS)
                locationStatus.value = LocationStatus.UPDATED
            }
        }
    }

    /** Manually entered coordinates; cancels any GPS lookup in progress so it can't overwrite them. */
    fun setManualLocation(latitude: Double, longitude: Double) {
        require(GltSettings.isValidLatitude(latitude) && GltSettings.isValidLongitude(longitude))
        locationJob?.cancel()
        locationStatus.value = LocationStatus.IDLE
        viewModelScope.launch { repository.setLocation(latitude, longitude, LocationSource.MANUAL) }
    }

    fun setTargetSunsetMinutes(minutes: Int) {
        require(minutes in 0 until GltSettings.MINUTES_PER_DAY)
        viewModelScope.launch { repository.setTargetSunsetMinutes(minutes) }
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
                GltViewModel(SettingsRepository.create(app), DeviceLocationProvider(app))
            }
        }
    }
}
