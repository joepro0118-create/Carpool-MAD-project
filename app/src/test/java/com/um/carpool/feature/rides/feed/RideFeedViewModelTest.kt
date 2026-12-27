package com.um.carpool.feature.rides.feed

import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.feature.rides.feed.domain.RideFeedRepository
import com.um.carpool.feature.rides.feed.ui.RideFeedViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RideFeedViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeRideFeedRepository : RideFeedRepository {
        val state = MutableStateFlow<Resource<List<Ride>>>(Resource.Loading)
        var subscriptions = 0

        override fun observeUpcomingRides(): Flow<Resource<List<Ride>>> {
            subscriptions++
            return state
        }
    }

    private val fskRide = Ride(id = "a", originFaculty = "FSKTM", destinationZone = "KK12", availableSeats = 1, totalSeats = 3, genderPreference = "Female Only")
    private val lawRide = Ride(id = "b", originFaculty = "Law", destinationZone = "KK1", availableSeats = 2, totalSeats = 3, genderPreference = "No Preference")

    /** stateIn uses WhileSubscribed, so a collector is needed to start the upstream. */
    private fun TestScope.startCollecting(viewModel: RideFeedViewModel) {
        backgroundScope.launch(testDispatcher) { viewModel.rides.collect {} }
    }

    @Test
    fun `starts in Loading then shows repository data`() = runTest {
        val repo = FakeRideFeedRepository()
        val viewModel = RideFeedViewModel(repo)
        startCollecting(viewModel)

        assertEquals(Resource.Loading, viewModel.rides.value)

        repo.state.value = Resource.Success(listOf(fskRide, lawRide))
        assertEquals(Resource.Success(listOf(fskRide, lawRide)), viewModel.rides.value)
    }

    @Test
    fun `selecting a faculty filters the loaded list without reloading`() = runTest {
        val repo = FakeRideFeedRepository()
        val viewModel = RideFeedViewModel(repo)
        startCollecting(viewModel)
        repo.state.value = Resource.Success(listOf(fskRide, lawRide))

        viewModel.onPickupFacultySelected("Law")

        assertEquals(Resource.Success(listOf(lawRide)), viewModel.rides.value)
        assertEquals(1, repo.subscriptions)
    }

    @Test
    fun `selecting a gender preference filters the loaded list without reloading`() = runTest {
        val repo = FakeRideFeedRepository()
        val viewModel = RideFeedViewModel(repo)
        startCollecting(viewModel)
        repo.state.value = Resource.Success(listOf(fskRide, lawRide))

        viewModel.onGenderPreferenceSelected("Female Only")

        assertEquals(Resource.Success(listOf(fskRide)), viewModel.rides.value)
        assertEquals(1, repo.subscriptions)
    }

    @Test
    fun `clearing filters restores the full list`() = runTest {
        val repo = FakeRideFeedRepository()
        val viewModel = RideFeedViewModel(repo)
        startCollecting(viewModel)
        repo.state.value = Resource.Success(listOf(fskRide, lawRide))

        viewModel.onDestinationSelected("KK12")
        assertEquals(Resource.Success(listOf(fskRide)), viewModel.rides.value)

        viewModel.clearFilters()
        assertEquals(Resource.Success(listOf(fskRide, lawRide)), viewModel.rides.value)
    }

    @Test
    fun `errors are passed through and retry resubscribes`() = runTest {
        val repo = FakeRideFeedRepository()
        val viewModel = RideFeedViewModel(repo)
        startCollecting(viewModel)

        repo.state.value = Resource.Error("offline")
        assertTrue(viewModel.rides.value is Resource.Error)

        viewModel.retry()
        assertEquals(2, repo.subscriptions)
    }
}
