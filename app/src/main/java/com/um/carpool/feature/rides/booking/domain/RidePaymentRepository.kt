package com.um.carpool.feature.rides.booking.domain

import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import kotlinx.coroutines.flow.Flow

enum class RidePaymentStatus { PENDING, REPORTED, CONFIRMED, NO_SHOW }

enum class RidePaymentAction { REPORT, CONFIRM }

data class RidePayment(
    val riderId: String,
    val riderName: String,
    val status: RidePaymentStatus,
    val shareRm: Double?
)

interface RidePaymentRepository {
    fun observeRidePayments(ride: Ride, userId: String): Flow<Resource<List<RidePayment>>>
    suspend fun updateRidePayment(rideId: String, riderId: String, action: RidePaymentAction): Result<Unit>
}
