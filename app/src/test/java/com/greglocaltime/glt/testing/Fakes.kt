package com.greglocaltime.glt.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.greglocaltime.glt.location.Coordinates
import com.greglocaltime.glt.location.LocationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemoryPreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val mutex = Mutex()
    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock { transform(state.value).also { state.value = it } }
}

class FakeLocationProvider(
    var permission: Boolean = true,
    var location: Coordinates? = null,
) : LocationProvider {
    var requests = 0
        private set

    /** When set, lookups suspend until it completes (to test in-flight lookups). */
    var pending: CompletableDeferred<Coordinates?>? = null

    override fun hasPermission() = permission

    override suspend fun currentLocation(): Coordinates? {
        requests++
        return pending?.await() ?: location
    }
}
