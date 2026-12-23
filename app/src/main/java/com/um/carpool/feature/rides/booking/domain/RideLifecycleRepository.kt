package com.um.carpool.feature.rides.booking.domain

enum class RideLifecycleAction { START, COMPLETE, CANCEL_RIDE, CANCEL_BOOKING }

interface RideLifecycleRepository {
    suspend fun updateRideLifecycle(
        rideId: String,
        action: RideLifecycleAction,
        distanceKm: Double?
    ): Result<Unit>
}
