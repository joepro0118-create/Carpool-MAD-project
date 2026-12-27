package com.um.carpool.feature.rides.feed

import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideCatalog
import com.um.carpool.feature.rides.feed.domain.CAMPUS_ZONE
import com.um.carpool.feature.rides.feed.domain.RideFilter
import com.um.carpool.feature.rides.feed.domain.applyFilter
import com.um.carpool.feature.rides.feed.domain.matches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class RideFilterTest {

    private val fivePm = RideCatalog.DISMISSAL_SLOTS.first { it.hourOfDay == 17 }

    private fun departingAt(hour: Int, minute: Int): Long =
        LocalDate.of(2026, 12, 22).atTime(LocalTime.of(hour, minute)).atZone(CAMPUS_ZONE).toInstant().toEpochMilli()

    private fun ride(
        id: String = "r",
        faculty: String = "FSKTM",
        destination: String = "Section 17",
        hour: Int = 17,
        minute: Int = 0,
        genderPreference: String = "No Preference"
    ) = Ride(
        id = id,
        originFaculty = faculty,
        destinationZone = destination,
        departureEpochMillis = departingAt(hour, minute),
        availableSeats = 2,
        totalSeats = 3,
        genderPreference = genderPreference
    )

    @Test
    fun `empty filter keeps every ride`() {
        val rides = listOf(ride(id = "a"), ride(id = "b", faculty = "Law"))
        assertEquals(rides, rides.applyFilter(RideFilter()))
    }

    @Test
    fun `pickup faculty filter keeps only that faculty`() {
        val rides = listOf(ride(id = "a", faculty = "FSKTM"), ride(id = "b", faculty = "Law"))
        val result = rides.applyFilter(RideFilter(pickupFaculty = "Law"))
        assertEquals(listOf("b"), result.map { it.id })
    }

    @Test
    fun `destination filter keeps only that corridor`() {
        val rides = listOf(ride(id = "a", destination = "KK12"), ride(id = "b", destination = "LRT Universiti"))
        val result = rides.applyFilter(RideFilter(destinationCorridor = "KK12"))
        assertEquals(listOf("a"), result.map { it.id })
    }

    @Test
    fun `time slot matches departures within 15 minutes either side`() {
        val filter = RideFilter(timeSlot = fivePm)
        assertTrue(ride(hour = 16, minute = 45).matches(filter))
        assertTrue(ride(hour = 17, minute = 0).matches(filter))
        assertTrue(ride(hour = 17, minute = 15).matches(filter))
    }

    @Test
    fun `time slot rejects departures outside the 15 minute window`() {
        val filter = RideFilter(timeSlot = fivePm)
        assertFalse(ride(hour = 16, minute = 44).matches(filter))
        assertFalse(ride(hour = 17, minute = 16).matches(filter))
        assertFalse(ride(hour = 18, minute = 0).matches(filter))
    }

    @Test
    fun `gender preference filter keeps only matching rides`() {
        val rides = listOf(
            ride(id = "a", genderPreference = "Female Only"),
            ride(id = "b", genderPreference = "No Preference")
        )
        val result = rides.applyFilter(RideFilter(genderPreference = "Female Only"))
        assertEquals(listOf("a"), result.map { it.id })
    }

    @Test
    fun `all filters combine with AND`() {
        val filter = RideFilter(
            pickupFaculty = "FSKTM",
            timeSlot = fivePm,
            destinationCorridor = "KK12",
            genderPreference = "Female Only"
        )
        assertTrue(
            ride(faculty = "FSKTM", destination = "KK12", hour = 17, minute = 10, genderPreference = "Female Only")
                .matches(filter)
        )
        assertFalse(
            ride(faculty = "Law", destination = "KK12", hour = 17, minute = 10, genderPreference = "Female Only")
                .matches(filter)
        )
        assertFalse(
            ride(faculty = "FSKTM", destination = "KK1", hour = 17, minute = 10, genderPreference = "Female Only")
                .matches(filter)
        )
        assertFalse(
            ride(faculty = "FSKTM", destination = "KK12", hour = 17, minute = 10, genderPreference = "No Preference")
                .matches(filter)
        )
    }

    @Test
    fun `isActive is false only when nothing is selected`() {
        assertFalse(RideFilter().isActive)
        assertTrue(RideFilter(destinationCorridor = "KK1").isActive)
        assertTrue(RideFilter(genderPreference = "Female Only").isActive)
    }
}
