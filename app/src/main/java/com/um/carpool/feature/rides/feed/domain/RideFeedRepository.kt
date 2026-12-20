package com.um.carpool.feature.rides.feed.domain

import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import kotlinx.coroutines.flow.Flow

interface RideFeedRepository {
    /**
     * Live list of upcoming rides with seats left, soonest first.
     * Emits Loading first, then a new Success every time `/rides` changes.
     */
    fun observeUpcomingRides(): Flow<Resource<List<Ride>>>
}
