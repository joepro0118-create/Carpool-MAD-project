package com.um.carpool.feature.rides.booking.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.auth.domain.model.RiderGender
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.rides.booking.domain.BookingException
import com.um.carpool.feature.rides.booking.domain.BookingRepository
import com.um.carpool.feature.rides.booking.domain.RideLifecycleAction
import com.um.carpool.feature.rides.booking.domain.RideLifecycleRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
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

data class RideLifecycleDialogState(
    val action: RideLifecycleAction,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
)

data class RideDetailUiState(
    val ride: Resource<Ride> = Resource.Loading,
    val currentUserId: String? = null,
    val isBookedByMe: Boolean = false,
    val dialog: BookingDialogState = BookingDialogState.Hidden,
    val lifecycleDialog: RideLifecycleDialogState? = null,
    val pickupPin: PickupPoint? = null,
    val checkedInCount: Int? = null
) {
    val isMyRide: Boolean
        get() = currentUserId != null && ride.dataOrNull()?.driverId == currentUserId

    val canSeeVehicle: Boolean
        get() = ride.dataOrNull()?.status?.let { it != RideStatus.CANCELLED } == true &&
            (isMyRide || isBookedByMe)

    val canSeePickupPin: Boolean
        get() = (isMyRide || isBookedByMe) && ride.dataOrNull()?.status?.let {
            it.isBeforeStart || it == RideStatus.IN_PROGRESS
        } == true

    /** Why the driver cannot start yet, or null when starting is allowed or the count is still loading. */
    val startBlockedReason: String?
        get() = when {
            driverAction != RideLifecycleAction.START || checkedInCount != 0 -> null
            ride.dataOrNull()?.bookedSeats == 0 ->
                "No one has booked this ride yet. You need at least one checked-in passenger to start."
            else -> "No passengers are checked in yet. Check in at least one on the pickup map before starting."
        }

    val driverAction: RideLifecycleAction?
        get() = if (!isMyRide) null else when (ride.dataOrNull()?.status) {
            RideStatus.OPEN, RideStatus.FULL -> RideLifecycleAction.START
            RideStatus.IN_PROGRESS -> RideLifecycleAction.COMPLETE
            else -> null
        }

    val cancellationAction: RideLifecycleAction?
        get() = if (ride.dataOrNull()?.status?.isBeforeStart != true) null else when {
            isMyRide -> RideLifecycleAction.CANCEL_RIDE
            isBookedByMe -> RideLifecycleAction.CANCEL_BOOKING
            else -> null
        }

    fun canPerform(action: RideLifecycleAction): Boolean =
        action == driverAction || action == cancellationAction
}

class BookingViewModel(
    private val rideId: String,
    private val bookingRepository: BookingRepository,
    private val authRepository: AuthRepository,
    private val lifecycleRepository: RideLifecycleRepository
) : ViewModel() {

    private val currentUserId: String? = authRepository.getCurrentUserId()

    private val _uiState = MutableStateFlow(RideDetailUiState(currentUserId = currentUserId))
    val uiState: StateFlow<RideDetailUiState> = _uiState.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val rideVehicle = uiState
        .map { it.canSeeVehicle }
        .distinctUntilChanged()
        .mapLatest { allowed -> if (allowed) bookingRepository.getRideVehicle(rideId).getOrNull() else null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), null)

    private var rideJob: Job? = null

    init {
        observeRide()
        observeParticipantDetails()
        if (currentUserId != null) {
            viewModelScope.launch {
                bookingRepository.observeIsBooked(rideId, currentUserId).collect { booked ->
                    _uiState.update { it.copy(isBookedByMe = booked).dismissUnavailableAction() }
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeParticipantDetails() {
        viewModelScope.launch {
            uiState.map { it.canSeePickupPin }
                .distinctUntilChanged()
                .flatMapLatest { allowed -> if (allowed) bookingRepository.observePickupPin(rideId) else flowOf(null) }
                .collect { pin -> _uiState.update { it.copy(pickupPin = pin, ride = it.ride.withPin(pin)) } }
        }
        viewModelScope.launch {
            uiState.map { it.driverAction == RideLifecycleAction.START }
                .distinctUntilChanged()
                .flatMapLatest { waiting ->
                    if (waiting) bookingRepository.observeCheckedInCount(rideId) else flowOf(null)
                }
                .collect { count -> _uiState.update { it.copy(checkedInCount = count) } }
        }
    }

    private fun Resource<Ride>.withPin(pin: PickupPoint?): Resource<Ride> =
        if (this is Resource.Success) Resource.Success(data.copy(pickupLocation = pin)) else this

    /** Restarts the live ride listener, e.g. after a network error. */
    fun retry() {
        observeRide()
    }

    private fun observeRide() {
        rideJob?.cancel()
        rideJob = viewModelScope.launch {
            bookingRepository.observeRide(rideId).collect { ride ->
                _uiState.update { current ->
                    val updated = current.copy(ride = ride.withPin(current.pickupPin))
                    if (ride is Resource.Success) updated.dismissUnavailableAction() else updated
                }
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
            val profile = authRepository.getUserProfile(passengerId).getOrNull()
            val preference = _uiState.value.ride.dataOrNull()?.genderPreference.orEmpty()
            if (!(profile?.riderGender ?: RiderGender.UNSPECIFIED).canJoin(preference)) {
                _uiState.update { it.copy(dialog = failed(BookingException.RiderNotEligible())) }
                return@launch
            }
            val passengerName = profile?.fullName.orEmpty().trim().take(80).ifBlank { "Passenger" }
            val passengerFaculty = profile?.faculty.orEmpty()
            bookingRepository.reserveSeat(rideId, passengerId, passengerName, passengerFaculty)
                .onSuccess { _uiState.update { it.copy(dialog = BookingDialogState.Success) } }
                .onFailure { error -> _uiState.update { it.copy(dialog = failed(error)) } }
        }
    }

    /** The dialog cannot be dismissed mid-transaction, so the result is always shown. */
    fun onDismissDialog() {
        if (_uiState.value.dialog == BookingDialogState.Processing) return
        _uiState.update { it.copy(dialog = BookingDialogState.Hidden) }
    }

    fun onLifecycleActionClicked(action: RideLifecycleAction) {
        _uiState.update { state ->
            if (state.lifecycleDialog == null && state.canPerform(action)) {
                state.copy(lifecycleDialog = RideLifecycleDialogState(action))
            } else {
                state
            }
        }
    }

    fun onDismissLifecycleDialog() {
        _uiState.update { state ->
            if (state.lifecycleDialog?.isSubmitting == true) state else state.copy(lifecycleDialog = null)
        }
    }

    fun onConfirmLifecycleAction(distanceKm: Double?) {
        val state = _uiState.value
        val dialog = state.lifecycleDialog ?: return
        if (dialog.isSubmitting || !state.canPerform(dialog.action)) return
        if (dialog.action == RideLifecycleAction.START && state.startBlockedReason != null) return
        _uiState.update { it.copy(lifecycleDialog = dialog.copy(isSubmitting = true, errorMessage = null)) }

        viewModelScope.launch {
            val result = lifecycleRepository.updateRideLifecycle(rideId, dialog.action, distanceKm)
            _uiState.update { current ->
                if (current.lifecycleDialog?.action != dialog.action) {
                    current
                } else {
                    current.copy(lifecycleDialog = result.exceptionOrNull()?.let { error ->
                        dialog.copy(errorMessage = error.message ?: "Could not update the ride. Try again.")
                    })
                }
            }
        }
    }

    private fun RideDetailUiState.dismissUnavailableAction(): RideDetailUiState {
        val pending = lifecycleDialog ?: return this
        return if (!pending.isSubmitting && pending.errorMessage == null && !canPerform(pending.action)) {
            copy(lifecycleDialog = null)
        } else {
            this
        }
    }

    private fun failed(error: Throwable) = BookingDialogState.Failed(
        message = error.message ?: "Could not book this seat. Please try again.",
        rideFull = error is BookingException.RideFull
    )
}
