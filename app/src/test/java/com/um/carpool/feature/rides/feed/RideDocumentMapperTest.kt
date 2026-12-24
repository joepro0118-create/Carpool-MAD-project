package com.um.carpool.feature.rides.feed

import com.google.firebase.Timestamp
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.rides.feed.data.RideDocumentMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Date

class RideDocumentMapperTest {

    @Test
    fun `maps a complete Firestore document`() {
        val departure = Date(1_798_000_000_000L)
        val ride = RideDocumentMapper.fromMap(
            id = "ride42",
            data = mapOf(
                "driverId" to "uid1",
                "driverName" to "Aisyah",
                "driverVerified" to true,
                "originFaculty" to "FSKTM",
                "destinationZone" to "KK12",
                "departureTimestamp" to Timestamp(departure),
                "availableSeats" to 2L,
                "totalSeats" to 4L,
                "estimatedDistanceKm" to 7.5,
                "baseFuelCostRm" to 12L,
                "genderPreference" to "No Preference",
                "status" to "OPEN"
            )
        )

        assertEquals(
            Ride(
                id = "ride42",
                driverId = "uid1",
                driverName = "Aisyah",
                driverVerified = true,
                originFaculty = "FSKTM",
                destinationZone = "KK12",
                departureEpochMillis = departure.time,
                availableSeats = 2,
                totalSeats = 4,
                estimatedDistanceKm = 7.5,
                baseFuelCostRm = 12.0,
                genderPreference = "No Preference",
                status = RideStatus.OPEN
            ),
            ride
        )
    }

    @Test
    fun `missing and wrongly typed fields fall back to safe defaults`() {
        val ride = RideDocumentMapper.fromMap(
            id = "broken",
            data = mapOf("availableSeats" to "three", "status" to "UNKNOWN_STATUS")
        )

        assertEquals("broken", ride.id)
        assertEquals("", ride.driverName)
        assertFalse(ride.driverVerified)
        assertEquals(0, ride.availableSeats)
        assertEquals(0L, ride.departureEpochMillis)
        assertEquals(RideStatus.OPEN, ride.status)
    }

    @Test
    fun `status is matched case-insensitively`() {
        val ride = RideDocumentMapper.fromMap("r", mapOf("status" to "full"))
        assertEquals(RideStatus.FULL, ride.status)
    }

    @Test
    fun `estimated split cost divides between driver, booked riders and the new rider`() {
        // 4 seats, 2 already booked: driver + 2 booked + you = 4 people.
        val ride = Ride(totalSeats = 4, availableSeats = 2, baseFuelCostRm = 12.0)
        assertEquals(3.0, ride.estimatedSplitCostRm, 0.0001)
    }

    @Test
    fun `estimated split cost is zero when the trip cost is unknown`() {
        assertEquals(0.0, Ride(totalSeats = 3, availableSeats = 3).estimatedSplitCostRm, 0.0)
        assertNull(Ride(totalSeats = 3, availableSeats = 2).currentShareRm)
    }

    @Test
    fun `booked share follows booked seats and final share takes precedence`() {
        val ride = Ride(totalSeats = 3, availableSeats = 2, baseFuelCostRm = 6.0)
        assertEquals(3.0, ride.currentShareRm)
        assertEquals(2.0, ride.estimatedSplitCostRm, 0.0001)
        assertEquals(2.0, ride.copy(availableSeats = 1).currentShareRm)
        assertEquals(3.5, ride.copy(status = RideStatus.COMPLETED, finalShareRm = 3.5).currentShareRm)
    }

    @Test
    fun `ongoing share follows the check-in count including a solo drive`() {
        val data = mapOf("status" to "IN_PROGRESS", "totalSeats" to 2L, "baseFuelCostRm" to 6.0)
        val onePassenger = RideDocumentMapper.fromMap("r", data + ("checkedInPassengerCount" to 1L))
        val solo = RideDocumentMapper.fromMap("r", data + ("checkedInPassengerCount" to 0L))

        assertEquals(1, onePassenger.checkedInPassengerCount)
        assertEquals(3.0, onePassenger.currentShareRm)
        assertEquals(6.0, solo.currentShareRm)
    }
}
