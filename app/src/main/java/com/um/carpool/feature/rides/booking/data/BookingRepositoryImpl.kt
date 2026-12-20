package com.um.carpool.feature.rides.booking.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.rides.booking.domain.BookingException
import com.um.carpool.feature.rides.booking.domain.BookingRepository
import com.um.carpool.feature.rides.booking.domain.RideDraft
import com.um.carpool.feature.rides.booking.domain.SeatReservationRules
import com.um.carpool.feature.rides.feed.data.RideDocumentMapper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

class BookingRepositoryImpl(
    appContext: Context,
    private val firestoreProvider: () -> FirebaseFirestore? = {
        if (FirebaseApp.getApps(appContext).isEmpty()) null else FirebaseFirestore.getInstance()
    }
) : BookingRepository {

    private fun requireFirestore(): FirebaseFirestore =
        checkNotNull(firestoreProvider()) { FIREBASE_MISSING_MESSAGE }

    override suspend fun postRide(draft: RideDraft): Result<String> = runCatching {
        val rideRef = requireFirestore().collection(RIDES).document()
        // Field names must match the contract documented on core.model.Ride.
        val data = mapOf(
            "driverId" to draft.driverId,
            "driverName" to draft.driverName,
            "driverVerified" to draft.driverVerified,
            "originFaculty" to draft.originFaculty,
            "destinationZone" to draft.destinationZone,
            "departureTimestamp" to Timestamp(Date(draft.departureEpochMillis)),
            "availableSeats" to draft.totalSeats,
            "totalSeats" to draft.totalSeats,
            // Role 4 fills distance and fuel cost from the Distance Matrix API.
            "estimatedDistanceKm" to 0.0,
            "baseFuelCostRm" to 0.0,
            "genderPreference" to draft.genderPreference,
            "status" to RideStatus.OPEN.name,
            "createdAt" to FieldValue.serverTimestamp()
        )
        rideRef.set(data).await()
        rideRef.id
    }

    override fun observeRide(rideId: String): Flow<Resource<Ride>> = callbackFlow {
        trySend(Resource.Loading)
        val firestore = firestoreProvider()
        if (firestore == null) {
            trySend(Resource.Error(FIREBASE_MISSING_MESSAGE))
            close()
            return@callbackFlow
        }

        val registration = firestore.collection(RIDES).document(rideId)
            .addSnapshotListener { snapshot, error ->
                when {
                    error != null ->
                        trySend(Resource.Error(error.localizedMessage ?: "Could not load this ride.", error))

                    snapshot == null || !snapshot.exists() ->
                        trySend(Resource.Error(BookingException.RideNotFound().message.orEmpty()))

                    else ->
                        trySend(Resource.Success(RideDocumentMapper.fromMap(snapshot.id, snapshot.data.orEmpty())))
                }
            }
        awaitClose { registration.remove() }
    }

    override fun observeIsBooked(rideId: String, passengerId: String): Flow<Boolean> = callbackFlow {
        val firestore = firestoreProvider()
        if (firestore == null) {
            trySend(false)
            close()
            return@callbackFlow
        }

        val registration = bookingRef(firestore, rideId, passengerId)
            .addSnapshotListener { snapshot, _ -> trySend(snapshot?.exists() == true) }
        awaitClose { registration.remove() }
    }

    /**
     * FR-2.3 concurrency-safe booking.
     *
     * Firestore transactions read the ride, and if another rider writes to it before
     * this transaction commits, Firestore discards our attempt and re-runs the block
     * with fresh data. So two riders can never both take the last seat, and
     * availableSeats can never go below zero.
     */
    override suspend fun reserveSeat(
        rideId: String,
        passengerId: String,
        passengerName: String
    ): Result<String> {
        val firestore = firestoreProvider()
            ?: return Result.failure(IllegalStateException(FIREBASE_MISSING_MESSAGE))
        if (passengerId.isBlank()) return Result.failure(BookingException.NotSignedIn())

        val rideRef = firestore.collection(RIDES).document(rideId)
        // The booking ID is the passenger's uid, so one rider can hold at most one
        // seat per ride and the transaction can check for it with a single read.
        val bookingRef = bookingRef(firestore, rideId, passengerId)

        return try {
            firestore.runTransaction { transaction ->
                // Firestore requires all reads before any writes in a transaction.
                val rideSnapshot = transaction.get(rideRef)
                val alreadyBooked = transaction.get(bookingRef).exists()

                val ride = if (rideSnapshot.exists()) {
                    RideDocumentMapper.fromMap(rideSnapshot.id, rideSnapshot.data.orEmpty())
                } else {
                    null
                }

                val update = SeatReservationRules.reserve(
                    ride = ride,
                    passengerId = passengerId,
                    alreadyBooked = alreadyBooked,
                    nowMillis = System.currentTimeMillis()
                )

                transaction.update(
                    rideRef,
                    mapOf(
                        "availableSeats" to update.newAvailableSeats,
                        "status" to update.newStatus.name
                    )
                )
                transaction.set(
                    bookingRef,
                    mapOf(
                        "rideId" to rideId,
                        "riderId" to passengerId,
                        "riderName" to passengerName,
                        "pickupNote" to "",
                        // Snapshot of the feed estimate; Role 4 recalculates the real split.
                        "calculatedShareRm" to (ride?.estimatedSplitCostRm ?: 0.0),
                        "paymentStatus" to "PENDING",
                        "sosTriggered" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                bookingRef.id
            }.await().let { Result.success(it) }
        } catch (e: Exception) {
            // Firestore may wrap the exception we threw inside the transaction.
            Result.failure(e.findBookingException() ?: e)
        }
    }

    private fun bookingRef(firestore: FirebaseFirestore, rideId: String, passengerId: String) =
        firestore.collection(RIDES).document(rideId).collection(BOOKINGS).document(passengerId)

    private fun Throwable.findBookingException(): BookingException? =
        generateSequence(this) { it.cause }.filterIsInstance<BookingException>().firstOrNull()

    companion object {
        const val RIDES = "rides"
        const val BOOKINGS = "bookings"
        private const val FIREBASE_MISSING_MESSAGE =
            "Firebase is not configured. Place google-services.json inside app/ and rebuild."
    }
}
