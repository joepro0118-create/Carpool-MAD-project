package com.um.carpool.feature.rides.booking.domain

import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideVehicle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface BookingRepository {

    /** Saves a new ride to `/rides`. Returns the new ride ID. */
    suspend fun postRide(draft: RideDraft): Result<String>

    /** Live view of one ride, so seats left updates while the rider is looking at it. */
    fun observeRide(rideId: String): Flow<Resource<Ride>>

    /** Emits true while this passenger holds a booking on the ride. */
    fun observeIsBooked(rideId: String, passengerId: String): Flow<Boolean>

    /** Exact pickup pin. Firestore only allows the driver and passengers with an active booking to read it. */
    fun observePickupPin(rideId: String): Flow<PickupPoint?> = flowOf(null)

    /** Checked-in passengers, for the driver only. Emits null while the count is unknown. */
    fun observeCheckedInCount(rideId: String): Flow<Int?> = flowOf(null)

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
