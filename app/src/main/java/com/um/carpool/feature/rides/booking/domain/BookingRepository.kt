package com.um.carpool.feature.rides.booking.domain

import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideVehicle
import kotlinx.coroutines.flow.Flow

interface BookingRepository {

    /** Saves a new ride to `/rides`. Returns the new ride ID. */
    suspend fun postRide(draft: RideDraft): Result<String>

    /** Live view of one ride, so seats left updates while the rider is looking at it. */
    fun observeRide(rideId: String): Flow<Resource<Ride>>

    /** Emits true while this passenger holds a booking on the ride. */
    fun observeIsBooked(rideId: String, passengerId: String): Flow<Boolean>

    suspend fun getRideVehicle(rideId: String): Result<RideVehicle?>

    /**
     * Atomically takes one seat and creates the booking. Fails with a
     * [BookingException] (e.g. RideFull) when the seat cannot be reserved.
     * Returns the booking ID.
     */
    suspend fun reserveSeat(rideId: String, passengerId: String, passengerName: String = ""): Result<String>

    suspend fun reserveSeat(
        rideId: String,
        passengerId: String,
        passengerName: String,
        passengerFaculty: String
    ): Result<String> = reserveSeat(rideId, passengerId, passengerName)
}
