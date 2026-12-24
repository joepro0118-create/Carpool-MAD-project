package com.um.carpool.feature.rides.feed.data

import com.google.firebase.Timestamp
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import java.util.Date

/**
 * Converts a raw `/rides` document into a [Ride].
 *
 * Works on a plain Map rather than a DocumentSnapshot so it can be unit-tested
 * on the JVM, and reads numbers loosely because Firestore returns Long or Double
 * depending on how the value was written.
 */
object RideDocumentMapper {

    fun fromMap(id: String, data: Map<String, Any?>): Ride = Ride(
        id = id,
        driverId = data.string("driverId"),
        driverName = data.string("driverName"),
        driverVerified = data["driverVerified"] as? Boolean ?: false,
        originFaculty = data.string("originFaculty"),
        destinationZone = data.string("destinationZone"),
        departureEpochMillis = toEpochMillis(data["departureTimestamp"]),
        availableSeats = data.number("availableSeats").toInt(),
        totalSeats = data.number("totalSeats").toInt(),
        estimatedDistanceKm = data.number("estimatedDistanceKm"),
        baseFuelCostRm = data.number("baseFuelCostRm"),
        tollsRm = data.number("tollsRm").takeIf { it in 0.0..9999999.99 } ?: 0.0,
        finalShareRm = (data["finalShareRm"] as? Number)?.toDouble()?.takeIf { it.isFinite() && it >= 0 },
        checkedInPassengerCount = (data["checkedInPassengerCount"] as? Number)?.toInt()?.takeIf { it in 0..6 },
        genderPreference = data.string("genderPreference"),
        status = RideStatus.fromFirestore(data["status"] as? String),
        pickupLocation = (data["pickupLocation"] as? Map<*, *>)?.let { point ->
            PickupPoint.from(
                (point["latitude"] as? Number)?.toDouble(),
                (point["longitude"] as? Number)?.toDouble()
            )
        }
    )

    private fun Map<String, Any?>.string(key: String): String = this[key] as? String ?: ""

    private fun Map<String, Any?>.number(key: String): Double = (this[key] as? Number)?.toDouble() ?: 0.0

    private fun toEpochMillis(value: Any?): Long = when (value) {
        is Timestamp -> value.toDate().time
        is Date -> value.time
        is Number -> value.toLong()
        else -> 0L
    }
}
