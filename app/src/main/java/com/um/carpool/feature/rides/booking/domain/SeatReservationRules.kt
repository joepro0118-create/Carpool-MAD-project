package com.um.carpool.feature.rides.booking.domain

import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus

/** The ride fields to write when a seat is taken. */
data class SeatUpdate(
    val newAvailableSeats: Int,
    val newStatus: RideStatus
)

/**
 * Decides whether one seat can be reserved, given the ride as read inside the
 * transaction. Kept free of Firestore so the rules can be unit-tested on the JVM.
 *
 * Firestore re-runs the whole transaction (and so this check) if another rider
 * changed the ride in between, which is what prevents overbooking.
 */
object SeatReservationRules {

    /** @throws BookingException when the seat cannot be reserved. */
    fun reserve(
        ride: Ride?,
        passengerId: String,
        alreadyBooked: Boolean,
        nowMillis: Long
    ): SeatUpdate {
        if (ride == null) throw BookingException.RideNotFound()
        if (ride.driverId == passengerId) throw BookingException.OwnRide()
        if (alreadyBooked) throw BookingException.AlreadyBooked()

        val stillBookable = ride.status == RideStatus.OPEN || ride.status == RideStatus.FULL
        if (!stillBookable || ride.departureEpochMillis < nowMillis) throw BookingException.RideNotOpen()

        if (ride.status == RideStatus.FULL || ride.availableSeats <= 0) throw BookingException.RideFull()

        val seatsLeft = ride.availableSeats - 1
        return SeatUpdate(
            newAvailableSeats = seatsLeft,
            newStatus = if (seatsLeft == 0) RideStatus.FULL else RideStatus.OPEN
        )
    }
}
