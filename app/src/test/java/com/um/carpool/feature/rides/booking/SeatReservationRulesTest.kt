package com.um.carpool.feature.rides.booking

import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.rides.booking.domain.BookingException
import com.um.carpool.feature.rides.booking.domain.SeatReservationRules
import com.um.carpool.feature.rides.booking.domain.SeatUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class SeatReservationRulesTest {

    private val now = 1_000_000L
    private val openRide = Ride(
        id = "r1",
        driverId = "driver",
        departureEpochMillis = now + 3_600_000,
        availableSeats = 3,
        totalSeats = 3,
        status = RideStatus.OPEN
    )

    private fun reserve(ride: Ride?, passenger: String = "rider", alreadyBooked: Boolean = false) =
        SeatReservationRules.reserve(ride, passenger, alreadyBooked, now)

    @Test
    fun `taking a seat decrements availableSeats and keeps the ride open`() {
        assertEquals(SeatUpdate(2, RideStatus.OPEN), reserve(openRide))
    }

    @Test
    fun `taking the last seat marks the ride FULL`() {
        assertEquals(SeatUpdate(0, RideStatus.FULL), reserve(openRide.copy(availableSeats = 1)))
    }

    @Test
    fun `no seats left throws RideFull`() {
        assertThrows(BookingException.RideFull::class.java) { reserve(openRide.copy(availableSeats = 0)) }
        assertThrows(BookingException.RideFull::class.java) {
            reserve(openRide.copy(availableSeats = 0, status = RideStatus.FULL))
        }
    }

    @Test
    fun `RideFull keeps the message required by the spec`() {
        val error = assertThrows(BookingException.RideFull::class.java) { reserve(openRide.copy(availableSeats = 0)) }
        assertEquals(true, error.message?.startsWith("Ride Full"))
    }

    @Test
    fun `missing ride throws RideNotFound`() {
        assertThrows(BookingException.RideNotFound::class.java) { reserve(null) }
    }

    @Test
    fun `driver cannot book own ride`() {
        assertThrows(BookingException.OwnRide::class.java) { reserve(openRide, passenger = "driver") }
    }

    @Test
    fun `rider cannot book the same ride twice`() {
        assertThrows(BookingException.AlreadyBooked::class.java) { reserve(openRide, alreadyBooked = true) }
    }

    @Test
    fun `departed or in-progress rides cannot be booked`() {
        assertThrows(BookingException.RideNotOpen::class.java) {
            reserve(openRide.copy(departureEpochMillis = now - 1))
        }
        assertThrows(BookingException.RideNotOpen::class.java) {
            reserve(openRide.copy(status = RideStatus.IN_PROGRESS))
        }
    }

    /**
     * Simulates Firestore's optimistic transactions: each rider reads the ride, applies
     * the rules, and only commits if nobody else wrote in between, otherwise retries.
     * 50 riders race for 3 seats: exactly 3 must win and seats must never go negative.
     */
    @Test
    fun `concurrent riders never overbook a ride`() = runBlocking {
        val store = AtomicReference(openRide)
        val riders = (1..50).map { "rider$it" }

        val results = riders.map { rider ->
            async(Dispatchers.Default) {
                while (true) {
                    val current = store.get()
                    val update = try {
                        SeatReservationRules.reserve(current, rider, alreadyBooked = false, nowMillis = now)
                    } catch (e: BookingException) {
                        return@async false
                    }
                    val next = current.copy(availableSeats = update.newAvailableSeats, status = update.newStatus)
                    if (store.compareAndSet(current, next)) return@async true
                    // Someone else committed first: retry with fresh data, like Firestore does.
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
        }.awaitAll()

        assertEquals(3, results.count { it })
        assertEquals(0, store.get().availableSeats)
        assertEquals(RideStatus.FULL, store.get().status)
    }
}
