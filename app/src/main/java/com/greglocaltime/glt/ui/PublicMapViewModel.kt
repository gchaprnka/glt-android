package com.greglocaltime.glt.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.greglocaltime.glt.map.MapPoint
import com.greglocaltime.glt.map.MapPointLoader
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

sealed interface MapPointsState {
    data object Loading : MapPointsState
    data class Loaded(val points: List<MapPoint>) : MapPointsState
    data object Failed : MapPointsState
}

/** The public map's points. Kept for the activity, so reopening the map within a few minutes is instant. */
class PublicMapViewModel(
    private val loader: MapPointLoader,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow<MapPointsState>(MapPointsState.Loading)
    val state: StateFlow<MapPointsState> = _state.asStateFlow()

    private var loadedAtMillis: Long? = null
    private var job: Job? = null

    /** Loads the points unless they're loading now or were loaded in the last few minutes. */
    fun refreshIfStale() {
        if (job?.isActive == true) return
        val loadedAt = loadedAtMillis
        if (loadedAt != null && clock() - loadedAt in 0 until STALE_MILLIS) return
        load()
    }

    fun retry() {
        if (job?.isActive != true) load()
    }

    private fun load() {
        // A refresh keeps the old points on screen; only a first load (or a retry) shows the spinner.
        if (_state.value !is MapPointsState.Loaded) _state.value = MapPointsState.Loading
        job = viewModelScope.launch {
            _state.value = try {
                MapPointsState.Loaded(loader.load()).also { loadedAtMillis = clock() }
            } catch (_: IOException) {
                _state.value as? MapPointsState.Loaded ?: MapPointsState.Failed
            }
        }
    }

    private companion object {
        const val STALE_MILLIS = 5 * 60 * 1000L
    }
}
