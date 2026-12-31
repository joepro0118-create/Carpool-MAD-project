package com.um.carpool.feature.rides.booking.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.um.carpool.core.common.Resource
import com.um.carpool.feature.auth.domain.model.CampusCatalog
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.repository.AuthRepository
import com.um.carpool.feature.auth.domain.validation.AuthValidator
import com.um.carpool.feature.auth.domain.validation.ValidationResult
import com.um.carpool.feature.cost_safety.domain.CostCalculator
import com.um.carpool.feature.rides.booking.domain.BookingRepository
import com.um.carpool.feature.rides.booking.domain.PostRideValidator
import com.um.carpool.feature.rides.booking.domain.RideDraft
import com.um.carpool.feature.rides.booking.domain.RideDraftErrors
import com.um.carpool.feature.rides.feed.domain.CAMPUS_ZONE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class PostRideUiState(
    /** The driver's profile; posting needs their name and registered vehicle. */
    val profile: Resource<UserProfile> = Resource.Loading,
    val pickupFaculty: String = "",
    val destination: String = "",
    val departureDate: LocalDate? = null,
    val departureTime: LocalTime? = null,
    val seats: Int = 1,
    val genderPreference: String = CampusCatalog.GENDER_PREFERENCES.first(),
    val errors: RideDraftErrors = RideDraftErrors(),
    val isSubmitting: Boolean = false,
    val submitError: String? = null,
    /** Set once the ride is saved; the screen navigates away and then clears it. */
    val postedRideId: String? = null,
    val distance: String = "",
    val tolls: String = ""
) {
    val maxSeats: Int
        get() {
            val vehicle = profile.dataOrNull()?.vehicleInfo ?: return 0
            val isValid = AuthValidator.validateVehicleModel(vehicle.model) == ValidationResult.Valid &&
                AuthValidator.validateLicensePlate(vehicle.licensePlate) == ValidationResult.Valid &&
                AuthValidator.validateSeatCapacity(vehicle.seatCapacity) == ValidationResult.Valid
            return if (isValid) vehicle.seatCapacity else 0
        }

    val hasVehicle: Boolean
        get() = maxSeats > 0

    val distanceKm: BigDecimal?
        get() = CostCalculator.parseAmount(distance)?.takeIf { it.signum() > 0 }

    val tollsRm: BigDecimal?
        get() = if (tolls.isBlank()) BigDecimal.ZERO else {
            CostCalculator.parseAmount(tolls)?.setScale(2, RoundingMode.HALF_UP)
                ?.takeIf { it <= BigDecimal("9999999.99") }
        }

    val departureEpochMillis: Long?
        get() {
            val date = departureDate ?: return null
            val time = departureTime ?: return null
            return LocalDateTime.of(date, time).atZone(CAMPUS_ZONE).toInstant().toEpochMilli()
        }
}

class PostRideViewModel(
    private val authRepository: AuthRepository,
    private val bookingRepository: BookingRepository,
    private val nowMillis: () -> Long = System::currentTimeMillis
) : ViewModel() {

    private val _uiState = MutableStateFlow(PostRideUiState())
    val uiState: StateFlow<PostRideUiState> = _uiState.asStateFlow()

    init {
        loadProfile()
    }

    fun loadProfile() {
        val uid = authRepository.getCurrentUserId()
        if (uid == null) {
            _uiState.update { it.copy(profile = Resource.Error("Please sign in again to offer a ride.")) }
            return
        }
        _uiState.update { it.copy(profile = Resource.Loading) }
        viewModelScope.launch {
            authRepository.getUserProfile(uid)
                .onSuccess { profile ->
                    if (profile == null) {
                        _uiState.update { it.copy(profile = Resource.Error("Finish your profile before offering a ride.")) }
                    } else {
                        // Pre-fill from the profile so a typical post takes a few taps.
                        _uiState.update {
                            it.copy(
                                profile = Resource.Success(profile),
                                pickupFaculty = it.pickupFaculty.ifBlank { profile.faculty },
                                genderPreference = profile.genderPreference,
                                seats = profile.vehicleInfo?.seatCapacity?.coerceAtLeast(1) ?: 1
                            )
                        }
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(profile = Resource.Error(error.message ?: "Could not load your profile.", error))
                    }
                }
        }
    }

    fun onPickupFacultySelected(faculty: String) {
        _uiState.update { it.copy(pickupFaculty = faculty, errors = it.errors.copy(pickupFaculty = null)) }
    }

    fun onDestinationSelected(destination: String) {
        _uiState.update { it.copy(destination = destination, errors = it.errors.copy(destination = null)) }
    }

    fun onDateSelected(date: LocalDate) {
        _uiState.update { it.copy(departureDate = date, errors = it.errors.copy(departure = null)) }
    }

    fun onTimeSelected(time: LocalTime) {
        _uiState.update { it.copy(departureTime = time, errors = it.errors.copy(departure = null)) }
    }

    fun onSeatsSelected(seats: Int) {
        _uiState.update { it.copy(seats = seats, errors = it.errors.copy(seats = null)) }
    }

    fun onGenderPreferenceSelected(preference: String) {
        _uiState.update { it.copy(genderPreference = preference) }
    }

    fun onDistanceChanged(distance: String) {
        _uiState.update { it.copy(distance = distance, errors = it.errors.copy(distance = null)) }
    }

    fun onTollsChanged(tolls: String) {
        _uiState.update { it.copy(tolls = tolls, errors = it.errors.copy(tolls = null)) }
    }

    fun submit() {
        val state = _uiState.value
        val profile = state.profile.dataOrNull() ?: return
        if (state.isSubmitting || !state.hasVehicle) return

        val distance = state.distanceKm
        val tolls = state.tollsRm
        val errors = PostRideValidator.validate(
            pickupFaculty = state.pickupFaculty,
            destination = state.destination,
            departureEpochMillis = state.departureEpochMillis,
            seats = state.seats,
            maxSeats = state.maxSeats,
            nowMillis = nowMillis()
        ).copy(
            distance = if (distance == null) "Enter a valid road distance above zero." else null,
            tolls = if (tolls == null) "Enter a valid toll amount." else null
        )
        if (errors.hasErrors) {
            _uiState.update { it.copy(errors = errors) }
            return
        }

        val draft = RideDraft(
            driverId = profile.uid,
            driverName = profile.fullName,
            driverVerified = true,
            originFaculty = state.pickupFaculty,
            destinationZone = state.destination,
            departureEpochMillis = checkNotNull(state.departureEpochMillis),
            totalSeats = state.seats,
            genderPreference = state.genderPreference,
            estimatedDistanceKm = checkNotNull(distance),
            tollsRm = checkNotNull(tolls),
            vehicleModel = profile.vehicleInfo?.model.orEmpty().trim(),
            vehiclePlate = profile.vehicleInfo?.licensePlate.orEmpty().trim().uppercase()
        )

        _uiState.update { it.copy(isSubmitting = true, submitError = null) }
        viewModelScope.launch {
            authRepository.requireVerifiedCampusSession(profile.uid)
                .fold(
                    onSuccess = { bookingRepository.postRide(draft) },
                    onFailure = { Result.failure(it) }
                )
                .onSuccess { rideId ->
                    _uiState.update { it.copy(isSubmitting = false, postedRideId = rideId) }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(isSubmitting = false, submitError = error.message ?: "Could not post your ride.")
                    }
                }
        }
    }

    /** Called after navigation, so the form is clean when the driver posts again. */
    fun onPostedHandled() {
        _uiState.update { current ->
            PostRideUiState(
                profile = current.profile,
                pickupFaculty = current.pickupFaculty,
                genderPreference = current.genderPreference,
                seats = current.maxSeats.coerceAtLeast(1)
            )
        }
    }
}
