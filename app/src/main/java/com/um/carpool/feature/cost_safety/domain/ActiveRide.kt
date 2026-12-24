package com.um.carpool.feature.cost_safety.domain

import java.math.BigDecimal
import java.net.URLEncoder
import java.util.Locale

/** Ride details supplied by the booking screen when ride data is available. */
data class ActiveRide(
    val pickup: String = "",
    val destination: String = "",
    val driverName: String = "",
    val vehiclePlate: String = "",
    val passengerCapacity: Int = 6,
    val passengerCount: Int = 1,
    val tollsRm: BigDecimal = BigDecimal.ZERO,
    val vehicleModel: String = "",
    val pickupPin: MapPoint? = null
)

data class MapPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }

    val coordinates: String
        get() = String.format(Locale.US, "%.6f, %.6f", latitude, longitude)

    internal val mapsCoordinates: String
        get() = "$latitude,$longitude"
}

data class RideRoute(val distanceMeters: Int, val points: List<MapPoint>) {
    init {
        require(distanceMeters >= 0 && points.size >= 2)
    }

    val distanceKm: BigDecimal
        get() = BigDecimal.valueOf(distanceMeters.toLong(), 3).stripTrailingZeros()
}

object RideMessages {
    const val securityNumber = "0379677070"
    const val securityNumberDisplay = "03-7967 7070"

    fun share(ride: ActiveRide, location: MapPoint?): String = buildString {
        appendLine("UM-Ride trip details")
        appendRide(ride)
        if (location != null) appendLine("Current location: ${locationLink(location)}")
    }.trimEnd()

    fun emergency(ride: ActiveRide, location: MapPoint?): String = buildString {
        appendLine("UM-Ride SOS. I need assistance.")
        if (location != null) {
            appendLine("Coordinates: ${location.coordinates}")
            appendLine("Location: ${locationLink(location)}")
        } else {
            appendLine("Current location is unavailable.")
        }
        appendRide(ride)
    }.trimEnd()

    fun routeLink(ride: ActiveRide): String =
        "https://www.google.com/maps/dir/?api=1&travelmode=driving" +
            "&origin=${encode(ride.pickupPin?.mapsCoordinates ?: ride.pickup)}&destination=${encode(ride.destination)}"

    private fun StringBuilder.appendRide(ride: ActiveRide) {
        if (ride.driverName.isNotBlank()) appendLine("Driver: ${ride.driverName}")
        if (ride.vehicleModel.isNotBlank()) appendLine("Car model: ${ride.vehicleModel}")
        if (ride.vehiclePlate.isNotBlank()) appendLine("Vehicle plate: ${ride.vehiclePlate}")
        if (ride.pickup.isNotBlank()) appendLine("Pickup: ${ride.pickup}")
        ride.pickupPin?.let { appendLine("Saved pickup pin: ${locationLink(it)}") }
        if (ride.destination.isNotBlank()) appendLine("Destination: ${ride.destination}")
        if ((ride.pickupPin != null || ride.pickup.isNotBlank()) && ride.destination.isNotBlank()) {
            appendLine("Planned route: ${routeLink(ride)}")
        }
    }

    fun locationLink(point: MapPoint): String =
        "https://www.google.com/maps/search/?api=1&query=${encode(point.mapsCoordinates)}"

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
}
