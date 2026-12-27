package com.um.carpool.feature.rides.feed.domain

import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideCatalog
import com.um.carpool.core.model.TimeSlot
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Feed filter selections. A null field means "Any". */
data class RideFilter(
    val pickupFaculty: String? = null,
    val timeSlot: TimeSlot? = null,
    val destinationCorridor: String? = null,
    val genderPreference: String? = null
) {
    val isActive: Boolean
        get() = pickupFaculty != null ||
            timeSlot != null ||
            destinationCorridor != null ||
            genderPreference != null
}

/** Campus time is fixed so slot matching is correct even on a phone set to another zone. */
val CAMPUS_ZONE: ZoneId = ZoneId.of("Asia/Kuala_Lumpur")

fun Ride.matches(filter: RideFilter, zone: ZoneId = CAMPUS_ZONE): Boolean {
    if (filter.pickupFaculty != null && originFaculty != filter.pickupFaculty) return false
    if (filter.destinationCorridor != null && destinationZone != filter.destinationCorridor) return false
    if (filter.timeSlot != null && !departsWithin(filter.timeSlot, zone)) return false
    if (filter.genderPreference != null && !genderPreference.equals(filter.genderPreference, ignoreCase = true)) return false
    return true
}

private fun Ride.departsWithin(slot: TimeSlot, zone: ZoneId): Boolean {
    val departure = Instant.ofEpochMilli(departureEpochMillis).atZone(zone).toLocalTime()
    val departureMinute = departure.hour * 60 + departure.minute
    val slotMinute = slot.hourOfDay * 60
    return abs(departureMinute - slotMinute) <= RideCatalog.SLOT_WINDOW_MINUTES
}

fun List<Ride>.applyFilter(filter: RideFilter, zone: ZoneId = CAMPUS_ZONE): List<Ride> =
    if (!filter.isActive) this else filter { it.matches(filter, zone) }
