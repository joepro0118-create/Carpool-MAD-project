package com.um.carpool.feature.rides.booking.domain

import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.validation.AuthValidator
import java.math.BigDecimal

/** What the driver filled in on the Post Ride form, ready to save to `/rides`. */
data class RideDraft(
    val driverId: String,
    val driverName: String,
    val driverVerified: Boolean,
    val originFaculty: String,
    val destinationZone: String,
    val departureEpochMillis: Long,
    val totalSeats: Int,
    val genderPreference: String,
    val estimatedDistanceKm: BigDecimal = BigDecimal.ZERO,
    val tollsRm: BigDecimal = BigDecimal.ZERO
)

/** A driver counts as verified when their profile email is a UM student address. */
fun UserProfile.isVerifiedUmMember(): Boolean =
    siswaEmail.trim().lowercase().endsWith(AuthValidator.SISWA_DOMAIN)

/** Field errors for the Post Ride form. Null means the field is fine. */
data class RideDraftErrors(
    val pickupFaculty: String? = null,
    val destination: String? = null,
    val departure: String? = null,
    val seats: String? = null,
    val distance: String? = null,
    val tolls: String? = null
) {
    val hasErrors: Boolean
        get() = pickupFaculty != null || destination != null || departure != null ||
            seats != null || distance != null || tolls != null
}

object PostRideValidator {

    /** Riders need time to see and book a ride, so it must leave at least this far ahead. */
    const val MIN_LEAD_TIME_MINUTES: Long = 10

    fun validate(
        pickupFaculty: String,
        destination: String,
        departureEpochMillis: Long?,
        seats: Int,
        maxSeats: Int,
        nowMillis: Long
    ): RideDraftErrors = RideDraftErrors(
        pickupFaculty = if (pickupFaculty.isBlank()) "Choose a pickup faculty." else null,
        destination = if (destination.isBlank()) "Choose a destination." else null,
        departure = when {
            departureEpochMillis == null -> "Choose a departure date and time."
            departureEpochMillis < nowMillis + MIN_LEAD_TIME_MINUTES * 60_000 ->
                "Departure must be at least $MIN_LEAD_TIME_MINUTES minutes from now."
            else -> null
        },
        seats = if (seats !in 1..maxSeats) "Offer between 1 and $maxSeats seats." else null
    )
}
