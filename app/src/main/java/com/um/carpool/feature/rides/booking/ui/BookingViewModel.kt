package com.um.carpool.feature.rides.booking.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.rides.booking.domain.BookingException
import com.um.carpool.feature.rides.booking.domain.BookingRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Steps of the PassengerBookingDialog. */
sealed interface BookingDialogState {
    data object Hidden : BookingDialogState
    data object Confirming : BookingDialogState
    data object Processing : BookingDialogState
    data object Success : BookingDialogState
    data class Failed(val message: String, val rideFull: Boolean) : BookingDialogState
}

data class RideDetailUiState(
    val ride: Resource<Ride> = Resource.Loading,
    val currentUserId: String? = null,
    val isBookedByMe: Boolean = false,
    val dialog: BookingDialogState = BookingDialogState.Hidden
) {
    val isMyRide: Boolean
        get() = currentUserId != null && ride.dataOrNull()?.driverId == currentUserId
}

class BookingViewModel(
    private val rideId: String,
    private val bookingRepository: BookingRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val currentUserId: String? = authRepository.getCurrentUserId()

    private val _uiState = MutableStateFlow(RideDetailUiState(currentUserId = currentUserId))
    val uiState: StateFlow<RideDetailUiState> = _uiState.asStateFlow()

    private var rideJob: Job? = null

    init {
        observeRide()
        if (currentUserId != null) {
            viewModelScope.launch {
                bookingRepository.observeIsBooked(rideId, currentUserId).collect { booked ->
                    _uiState.update { it.copy(isBookedByMe = booked) }
                }
            }
        }
    }

    /** Restarts the live ride listener, e.g. after a network error. */
    fun retry() {
        observeRide()
    }

    private fun observeRide() {
        rideJob?.cancel()
        rideJob = viewModelScope.launch {
            bookingRepository.observeRide(rideId).collect { ride ->
                _uiState.update { it.copy(ride = ride) }
            }
        }
    }

    fun onBookSeatClicked() {
        _uiState.update { it.copy(dialog = BookingDialogState.Confirming) }
    }

    fun onConfirmBooking() {
        if (_uiState.value.dialog == BookingDialogState.Processing) return
        val passengerId = currentUserId
        if (passengerId == null) {
            _uiState.update { it.copy(dialog = failed(BookingException.NotSignedIn())) }
            return
        }

        _uiState.update { it.copy(dialog = BookingDialogState.Processing) }
        viewModelScope.launch {
            // The name lets the driver see who booked; booking still works without it.
            val passengerName = authRepository.getUserProfile(passengerId).getOrNull()?.fullName.orEmpty()
            bookingRepository.reserveSeat(rideId, passengerId, passengerName)
                .onSuccess { _uiState.update { it.copy(dialog = BookingDialogState.Success) } }
                .onFailure { error -> _uiState.update { it.copy(dialog = failed(error)) } }
        }
    }

    /** The dialog cannot be dismissed mid-transaction, so the result is always shown. */
    fun onDismissDialog() {
        if (_uiState.value.dialog == BookingDialogState.Processing) return
        _uiState.update { it.copy(dialog = BookingDialogState.Hidden) }
    }

    private fun failed(error: Throwable) = BookingDialogState.Failed(
        message = error.message ?: "Could not book this seat. Please try again.",
        rideFull = error is BookingException.RideFull
    )
}
