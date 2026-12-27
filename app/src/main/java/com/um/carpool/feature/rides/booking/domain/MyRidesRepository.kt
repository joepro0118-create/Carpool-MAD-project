package com.um.carpool.feature.rides.booking.domain

import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import kotlinx.coroutines.flow.Flow

interface MyRidesRepository {
    fun observeDrivingRides(driverId: String): Flow<Resource<List<Ride>>>
    fun observeBookedRides(riderId: String): Flow<Resource<List<Ride>>>
}
