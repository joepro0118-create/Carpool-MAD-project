package com.um.carpool.core.ui

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.um.carpool.feature.rides.booking.data.BookingRepositoryImpl
import com.um.carpool.feature.rides.booking.domain.BookingException
import com.um.carpool.feature.rides.booking.domain.RideDraft
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookingTransactionTest {
    @Test
    fun fiftyRidersCannotOverbookTheLastSeat() = runBlocking {
        withBooking(1) { client, repository, rideId ->
            val startedAt = System.nanoTime()
            val results = attemptTogether(50) { index ->
                repository.reserveSeat(rideId, "passenger-$index", "QA passenger $index")
            }
            val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000.0
            val ride = client.database.collection("rides").document(rideId)
            val bookings = ride.collection("bookings").get(Source.SERVER).await()
            val rideData = ride.get(Source.SERVER).await()

            assertEquals(1, results.count { it.isSuccess })
            assertEquals(0L, rideData.getLong("availableSeats"))
            assertEquals("FULL", rideData.getString("status"))
            assertEquals(1, bookings.size())
            assertTrue(results.any { it.exceptionOrNull() is BookingException.RideFull })
            assertTrue(results.all { it.isSuccess || isFullOrContended(it.exceptionOrNull()) })
            InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply {
                putString("role6_booking_burst_ms", String.format(Locale.US, "%.1f", elapsedMillis))
                putInt("role6_booking_riders", results.size)
            })
        }
    }

    @Test
    fun repeatedRequestsFromOneRiderOnlyConsumeOneOfTwoSeats() = runBlocking {
        withBooking(2) { client, repository, rideId ->
            val results = attemptTogether(6) {
                repository.reserveSeat(rideId, "same-passenger", "QA passenger")
            }
            val ride = client.database.collection("rides").document(rideId)
            assertEquals(1, results.count { it.isSuccess })
            assertTrue(results.any { it.exceptionOrNull() is BookingException.AlreadyBooked })
            assertEquals(1L, ride.get(Source.SERVER).await().getLong("availableSeats"))
            assertEquals(1, ride.collection("bookings").get(Source.SERVER).await().size())
        }
    }

    private suspend fun withBooking(
        seats: Int,
        test: suspend (QaFirestore, BookingRepositoryImpl, String) -> Unit
    ) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val client = QaFirestore.open(context, QaFirestore.newProject(), QaFirestore.port("role6FirestorePort"))
        try {
            withTimeout(70_000) {
                val repository = BookingRepositoryImpl(context, firestoreProvider = { client.database })
                val rideId = repository.postRide(
                    RideDraft("qa-driver", "QA driver", true, "Engineering", "LRT Universiti",
                        System.currentTimeMillis() + 3_600_000, seats, "No Preference")
                ).getOrThrow()
                test(client, repository, rideId)
            }
        } finally {
            client.terminate()
        }
    }

    private suspend fun <T> attemptTogether(count: Int, operation: suspend (Int) -> T): List<T> =
        coroutineScope {
            val start = CompletableDeferred<Unit>()
            val requests = (1..count).map { index ->
                async(Dispatchers.Default) {
                    start.await()
                    operation(index)
                }
            }
            start.complete(Unit)
            requests.awaitAll()
        }

    private fun isFullOrContended(error: Throwable?): Boolean =
        error is BookingException.RideFull ||
            (error as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.ABORTED
}
