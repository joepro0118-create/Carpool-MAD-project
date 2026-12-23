package com.um.carpool.feature.rides.booking.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.rides.booking.domain.MyRidesRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal class MyRidesViewModel(
    userId: String,
    isDriver: Boolean,
    repository: MyRidesRepository
) : ViewModel() {
    private val reload = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val rides = reload
        .flatMapLatest {
            when {
                userId.isBlank() -> flowOf(Resource.Error("Sign in to see your rides."))
                isDriver -> repository.observeDrivingRides(userId)
                else -> repository.observeBookedRides(userId)
            }
        }
        .map { result ->
            result.map { rides ->
                val now = System.currentTimeMillis()
                val (past, ongoing) = rides.partition { it.status == RideStatus.COMPLETED || it.status == RideStatus.CANCELLED }
                val sortedOngoing = ongoing.sortedWith(
                    compareBy<Ride> { it.status != RideStatus.IN_PROGRESS }
                        .thenBy { it.departureEpochMillis < now }
                        .thenBy { it.departureEpochMillis }
                )
                sortedOngoing + past.sortedByDescending { it.departureEpochMillis }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Resource.Loading)

    fun retry() {
        reload.update { it + 1 }
    }
}
