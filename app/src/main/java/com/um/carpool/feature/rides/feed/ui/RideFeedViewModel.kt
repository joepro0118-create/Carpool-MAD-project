package com.um.carpool.feature.rides.feed.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.TimeSlot
import com.um.carpool.feature.rides.feed.domain.RideFeedRepository
import com.um.carpool.feature.rides.feed.domain.RideFilter
import com.um.carpool.feature.rides.feed.domain.applyFilter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

class RideFeedViewModel(
    private val repository: RideFeedRepository
) : ViewModel() {

    private val _filter = MutableStateFlow(RideFilter())
    val filter: StateFlow<RideFilter> = _filter.asStateFlow()

    // Bumping this restarts the Firestore listener, e.g. after an error.
    private val reloadTrigger = MutableStateFlow(0)

    /**
     * Filtering happens on the already-loaded list, so changing a dropdown
     * updates the feed instantly without another network round trip.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val rides: StateFlow<Resource<List<Ride>>> = reloadTrigger
        .flatMapLatest { repository.observeUpcomingRides() }
        .combine(_filter) { resource, filter -> resource.map { it.applyFilter(filter) } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = Resource.Loading
        )

    fun onPickupFacultySelected(faculty: String?) {
        _filter.update { it.copy(pickupFaculty = faculty) }
    }

    fun onTimeSlotSelected(slot: TimeSlot?) {
        _filter.update { it.copy(timeSlot = slot) }
    }

    fun onDestinationSelected(destination: String?) {
        _filter.update { it.copy(destinationCorridor = destination) }
    }

    fun onGenderPreferenceSelected(genderPreference: String?) {
        _filter.update { it.copy(genderPreference = genderPreference) }
    }

    fun clearFilters() {
        _filter.value = RideFilter()
    }

    fun retry() {
        reloadTrigger.update { it + 1 }
    }

    private companion object {
        // Keeps the listener alive across rotation so the feed does not reload.
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
