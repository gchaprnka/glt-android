package com.greglocaltime.glt.ui

import com.greglocaltime.glt.map.MapPoint
import com.greglocaltime.glt.map.MapPointLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PublicMapViewModelTest {

    private val point = MapPoint(39.3, -76.6, "")
    private var now = 0L
    private var calls = 0
    private var fail = false
    private val loader = MapPointLoader {
        calls++
        if (fail) throw IOException("offline")
        listOf(point)
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun loadsOnceThenOnlyWhenStale() {
        val viewModel = PublicMapViewModel(loader) { now }
        viewModel.refreshIfStale()
        assertEquals(MapPointsState.Loaded(listOf(point)), viewModel.state.value)
        now += 60_000
        viewModel.refreshIfStale()
        assertEquals(1, calls)
        now += 5 * 60_000
        viewModel.refreshIfStale()
        assertEquals(2, calls)
    }

    @Test
    fun failedRefreshKeepsThePoints() {
        val viewModel = PublicMapViewModel(loader) { now }
        viewModel.refreshIfStale()
        fail = true
        viewModel.retry()
        assertEquals(MapPointsState.Loaded(listOf(point)), viewModel.state.value)
    }

    @Test
    fun failedFirstLoadCanBeRetried() {
        fail = true
        val viewModel = PublicMapViewModel(loader) { now }
        viewModel.refreshIfStale()
        assertEquals(MapPointsState.Failed, viewModel.state.value)
        fail = false
        viewModel.retry()
        assertEquals(MapPointsState.Loaded(listOf(point)), viewModel.state.value)
    }
}
