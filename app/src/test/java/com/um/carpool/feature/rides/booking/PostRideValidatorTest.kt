package com.um.carpool.feature.rides.booking

import com.um.carpool.feature.rides.booking.domain.PostRideValidator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostRideValidatorTest {

    private val now = 1_000_000_000L
    private val oneHourLater = now + 3_600_000

    private fun validate(
        faculty: String = "FSKTM",
        destination: String = "KK12",
        departure: Long? = oneHourLater,
        seats: Int = 3,
        maxSeats: Int = 4
    ) = PostRideValidator.validate(faculty, destination, departure, seats, maxSeats, now)

    @Test
    fun `complete form has no errors`() {
        assertFalse(validate().hasErrors)
    }

    @Test
    fun `missing faculty and destination are reported`() {
        val errors = validate(faculty = "", destination = " ")
        assertNotNull(errors.pickupFaculty)
        assertNotNull(errors.destination)
    }

    @Test
    fun `departure is required and must be at least 10 minutes away`() {
        assertNotNull(validate(departure = null).departure)
        assertNotNull(validate(departure = now + 9 * 60_000).departure)
        assertNull(validate(departure = now + 10 * 60_000).departure)
    }

    @Test
    fun `seats must be between 1 and the vehicle capacity`() {
        assertNotNull(validate(seats = 0).seats)
        assertNotNull(validate(seats = 5, maxSeats = 4).seats)
        assertNull(validate(seats = 4, maxSeats = 4).seats)
        assertTrue(validate(seats = 5, maxSeats = 4).hasErrors)
    }
}
