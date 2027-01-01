package com.um.carpool.core.model

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Shared ride model, read by the feed (Role 2) and written by ride posting (Role 3).
 *
 * Firestore document contract for `/rides/{rideId}`:
 * | Field               | Type      | Notes                                             |
 * |---------------------|-----------|---------------------------------------------------|
 * | driverId            | String    | Firebase Auth uid of the driver                   |
 * | driverName          | String    | Copied from the driver profile at posting time    |
 * | driverVerified      | Boolean   | True when the driver signed up with a UM email     |
 * | originFaculty       | String    | One of CampusCatalog.FACULTIES                    |
 * | destinationZone     | String    | One of RideCatalog.DESTINATION_CORRIDORS          |
 * | departureTimestamp  | Timestamp | Firestore Timestamp                               |
 * | availableSeats      | Number    | Updated atomically when a booking changes         |
 * | totalSeats          | Number    | Passenger seats offered (excludes the driver)     |
 * | estimatedDistanceKm | Number    | Estimated road distance, 0 if unknown             |
 * | baseFuelCostRm      | Number    | Total trip fuel + toll cost in RM                 |
 * | tollsRm             | Number    | Planned tolls in RM, defaults to zero              |
 * | finalShareRm        | Number    | Per-person share set by ride completion           |
 * | checkedInPassengerCount | Number | Checked-in passengers recorded when the ride starts |
 * | genderPreference    | String    | One of CampusCatalog.GENDER_PREFERENCES           |
 * | status              | String    | OPEN, FULL, IN_PROGRESS, COMPLETED or CANCELLED    |
 *
 * Driver name and verification are copied onto the ride so the feed can render
 * a card from a single query instead of one extra profile read per ride.
 */
data class Ride(
    val id: String = "",
    val driverId: String = "",
    val driverName: String = "",
    val driverVerified: Boolean = false,
    val originFaculty: String = "",
    val destinationZone: String = "",
    val departureEpochMillis: Long = 0L,
    val availableSeats: Int = 0,
    val totalSeats: Int = 0,
    val estimatedDistanceKm: Double = 0.0,
    val baseFuelCostRm: Double = 0.0,
    val genderPreference: String = "",
    val status: RideStatus = RideStatus.OPEN,
    /** Loaded separately, and only for the driver and booked passengers. */
    val pickupLocation: PickupPoint? = null,
    val tollsRm: Double = 0.0,
    val finalShareRm: Double? = null,
    val checkedInPassengerCount: Int? = null
) {
    val bookedSeats: Int
        get() = (totalSeats - availableSeats).coerceAtLeast(0)

    val hasFareEstimate: Boolean
        get() = baseFuelCostRm.isFinite() && baseFuelCostRm >= 0.0 &&
            (baseFuelCostRm > 0.0 || estimatedDistanceKm > 0.0)

    /** The preview includes the passenger who is considering joining. */
    val estimatedSplitCostRm: Double
        get() = estimatedShare(2) ?: 0.0

    /** Before pickup use reservations. After pickup use the passengers who checked in. */
    val currentShareRm: Double?
        get() = finalShareRm ?: estimatedShare(1, checkedInPassengerCount ?: bookedSeats)

    private fun estimatedShare(additionalOccupants: Int, passengers: Int = bookedSeats): Double? =
        if (hasFareEstimate) {
            BigDecimal.valueOf(baseFuelCostRm)
                .divide(BigDecimal.valueOf(passengers.toLong() + additionalOccupants), 2, RoundingMode.HALF_UP)
                .toDouble()
        } else null
}

data class RideVehicle(val model: String, val licensePlate: String)

data class PickupPoint(val latitude: Double, val longitude: Double) {
    companion object {
        fun from(latitude: Double?, longitude: Double?): PickupPoint? =
            if (latitude != null && longitude != null && latitude in -90.0..90.0 && longitude in -180.0..180.0) {
                PickupPoint(latitude, longitude)
            } else null
    }
}

enum class RideStatus {
    OPEN,
    FULL,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED;

    val isBeforeStart: Boolean
        get() = this == OPEN || this == FULL

    companion object {
        /** Unknown or missing values fall back to OPEN so older documents still appear. */
        fun fromFirestore(value: String?): RideStatus =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: OPEN
    }
}
