package com.greglocaltime.glt.wear

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.greglocaltime.glt.core.GltCalculator
import com.greglocaltime.glt.core.SyncedSettings
import com.greglocaltime.glt.wear.complication.GltComplicationService
import com.greglocaltime.glt.wear.data.PhoneSettings
import com.greglocaltime.glt.wear.data.WearLocation
import com.greglocaltime.glt.wear.data.WearRepository
import com.greglocaltime.glt.wear.data.WearState
import com.greglocaltime.glt.wear.widget.GltWearWidget
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WearUiState(
    val state: WearState = WearState(),
    /** False until the stored state is read; only the sky is drawn before that. */
    val loaded: Boolean = false,
    val permissionDenied: Boolean = false,
)

class WearViewModel(
    private val repository: WearRepository,
    private val location: WearLocation?,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Called when anything the complication/widget shows changes (offset, target, format, location). */
    private val onComplicationDataChanged: suspend () -> Unit = {},
    /** The phone app's latest settings, or null without a phone. */
    private val fetchPhoneSettings: suspend () -> SyncedSettings? = { null },
    dayCheckIntervalMillis: Long = 60_000,
) : ViewModel() {

    private val permissionDenied = MutableStateFlow(false)
    private var locationJob: Job? = null

    val uiState: StateFlow<WearUiState> =
        combine(repository.state, permissionDenied) { s, denied -> WearUiState(s, loaded = true, permissionDenied = denied) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, WearUiState())

    init {
        // Recompute once per UTC day and right after a location change (same as the phone app).
        viewModelScope.launch {
            combine(repository.state, utcDays(dayCheckIntervalMillis)) { s, _ -> s }.collect {
                repository.refreshOffsetIfNeeded(clock())
            }
        }
        // Watch faces render GLT from the offset, so tell them when it (or the format) changes.
        viewModelScope.launch {
            repository.state
                .map { listOf(it.offsetMinutes, it.targetSunsetMinutes, it.use24HourClock, it.latitude, it.longitude) }
                .distinctUntilChanged()
                .drop(1)
                .collect { onComplicationDataChanged() }
        }
        // Catch up with the phone's settings (the listener service handles later changes).
        viewModelScope.launch {
            fetchPhoneSettings()?.let { repository.setSyncedSettings(it) }
        }
    }

    fun hasLocationPermission(): Boolean = location?.hasPermission() == true

    fun refreshLocation() {
        if (locationJob?.isActive == true) return
        locationJob = viewModelScope.launch {
            if (location == null || !location.hasPermission()) {
                permissionDenied.value = true
                return@launch
            }
            permissionDenied.value = false
            // While the phone's location wins, don't spend battery on a fix that would be ignored.
            if (!repository.state.first().needsOwnFix(clock())) return@launch
            // The fix's own time, so an old last-known fallback can't beat a newer phone fix.
            location.current()?.let { repository.setLocation(it.latitude, it.longitude, fixMillis = it.time) }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (granted) refreshLocation() else permissionDenied.value = true
    }

    private fun utcDays(intervalMillis: Long) = flow {
        while (true) {
            emit(GltCalculator.epochDayOf(clock()))
            delay(intervalMillis)
        }
    }.distinctUntilChanged()

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = requireNotNull(this[APPLICATION_KEY])
                WearViewModel(
                    repository = WearRepository.create(app),
                    location = WearLocation(app),
                    onComplicationDataChanged = {
                        GltComplicationService.requestUpdate(app)
                        GltWearWidget.updateAll(app)
                    },
                    fetchPhoneSettings = { PhoneSettings.fetch(app) },
                )
            }
        }
    }
}
