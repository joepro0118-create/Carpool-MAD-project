package com.um.carpool.feature.rides.booking.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.core.model.RideVehicle
import com.um.carpool.feature.cost_safety.domain.CostCalculator
import com.um.carpool.feature.rides.booking.domain.BookingException
import com.um.carpool.feature.rides.booking.domain.BookingRepository
import com.um.carpool.feature.rides.booking.domain.MyRidesRepository
import com.um.carpool.feature.rides.booking.domain.RideDraft
import com.um.carpool.feature.rides.booking.domain.RideLifecycleAction
import com.um.carpool.feature.rides.booking.domain.RideLifecycleRepository
import com.um.carpool.feature.rides.booking.domain.RidePayment
import com.um.carpool.feature.rides.booking.domain.RidePaymentAction
import com.um.carpool.feature.rides.booking.domain.RidePaymentRepository
import com.um.carpool.feature.rides.booking.domain.RidePaymentStatus
import com.um.carpool.feature.rides.booking.domain.SeatReservationRules
import com.um.carpool.feature.rides.feed.data.RideDocumentMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import java.util.Date

class BookingRepositoryImpl(
    appContext: Context,
    private val firestoreProvider: () -> FirebaseFirestore? = {
        if (FirebaseApp.getApps(appContext).isEmpty()) null else FirebaseFirestore.getInstance()
    }
) : BookingRepository, MyRidesRepository, RideLifecycleRepository, RidePaymentRepository {

    private fun requireFirestore(): FirebaseFirestore =
        checkNotNull(firestoreProvider()) { FIREBASE_MISSING_MESSAGE }

    override suspend fun postRide(draft: RideDraft): Result<String> = runCatching {
        val rideRef = requireFirestore().collection(RIDES).document()
        // Field names must match the contract documented on core.model.Ride.
        val fare = CostCalculator.calculate(draft.estimatedDistanceKm, draft.tollsRm, passengers = 0)
        val data = mutableMapOf(
            "driverId" to draft.driverId,
            "driverName" to draft.driverName,
            "driverVerified" to draft.driverVerified,
            "originFaculty" to draft.originFaculty,
            "destinationZone" to draft.destinationZone,
            "departureTimestamp" to Timestamp(Date(draft.departureEpochMillis)),
            "availableSeats" to draft.totalSeats,
            "totalSeats" to draft.totalSeats,
            "estimatedDistanceKm" to draft.estimatedDistanceKm.toDouble(),
            "baseFuelCostRm" to fare.totalRm.toDouble(),
            "genderPreference" to draft.genderPreference,
            "status" to RideStatus.OPEN.name,
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (draft.estimatedDistanceKm.signum() > 0) data["tollsRm"] = fare.tollsRm.toDouble()
        try {
            rideRef.set(data).await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                throw IllegalStateException(
                    "Could not post this ride. Check your verified student email, registered vehicle, and seat count.",
                    e
                )
            }
            throw e
        }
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

    override suspend fun getRideVehicle(rideId: String): Result<RideVehicle?> = try {
        val data = FirebaseFunctions.getInstance().getHttpsCallable("getRideVehicle")
            .call(mapOf("rideId" to rideId)).await().getData() as? Map<*, *>
        val model = (data?.get("model") as? String).orEmpty()
        val plate = (data?.get("licensePlate") as? String).orEmpty()
        Result.success(RideVehicle(model, plate).takeIf { model.isNotBlank() || plate.isNotBlank() })
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

    override fun observeDrivingRides(driverId: String): Flow<Resource<List<Ride>>> {
        val firestore = firestoreProvider() ?: return flowOf(Resource.Error(FIREBASE_MISSING_MESSAGE))
        return firestore.collection(RIDES).whereEqualTo("driverId", driverId).observeRideList()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeBookedRides(riderId: String): Flow<Resource<List<Ride>>> {
        val firestore = firestoreProvider() ?: return flowOf(Resource.Error(FIREBASE_MISSING_MESSAGE))
        val rides = firestore.collection(RIDES)
        return firestore.collectionGroup(BOOKINGS)
            .whereEqualTo("riderId", riderId)
            .observeDocuments { bookings ->
                bookings.mapNotNull { booking ->
                    booking.reference.parent.parent?.takeIf { it.parent.path == rides.path }?.id
                }.toSet()
            }
            .distinctUntilChanged()
            .flatMapLatest { bookingIds ->
                when (bookingIds) {
                    Resource.Loading -> flowOf(Resource.Loading)
                    is Resource.Error -> flowOf(bookingIds)
                    is Resource.Success -> {
                        val queries = bookingIds.data.sorted().chunked(MAX_IDS_PER_QUERY).map { ids ->
                            rides.whereIn(FieldPath.documentId(), ids).observeRideList()
                        }
                        if (queries.isEmpty()) {
                            flowOf(Resource.Success(emptyList()))
                        } else {
                            combine(queries) { results ->
                                results.filterIsInstance<Resource.Error>().firstOrNull()
                                    ?: if (results.any { it == Resource.Loading }) {
                                        Resource.Loading
                                    } else {
                                        Resource.Success(results.flatMap { it.dataOrNull().orEmpty() })
                                    }
                            }
                        }
                    }
                }
            }
    }

    private fun Query.observeRideList(): Flow<Resource<List<Ride>>> = observeDocuments { documents ->
        documents.map { RideDocumentMapper.fromMap(it.id, it.data.orEmpty()) }
    }

    override fun observeRidePayments(ride: Ride, userId: String): Flow<Resource<List<RidePayment>>> {
        val firestore = firestoreProvider() ?: return flowOf(Resource.Error(FIREBASE_MISSING_MESSAGE))
        val bookings = firestore.collection(RIDES).document(ride.id).collection(BOOKINGS)
        val query = if (ride.driverId == userId) bookings else bookings.whereEqualTo("riderId", userId)
        return query.observeDocuments("Could not load payment status. Try again.") { documents ->
            documents.map { booking ->
                RidePayment(
                    riderId = booking.id,
                    riderName = booking.getString("riderName").orEmpty().ifBlank { "Passenger" },
                    status = RidePaymentStatus.entries.firstOrNull { it.name == booking.getString("paymentStatus") }
                        ?: RidePaymentStatus.PENDING,
                    shareRm = booking.getDouble("calculatedShareRm") ?: ride.finalShareRm
                )
            }
        }
    }

    private fun <T> Query.observeDocuments(
        errorMessage: String = "Could not load your rides. Please try again.",
        transform: (List<DocumentSnapshot>) -> T
    ): Flow<Resource<T>> =
        callbackFlow {
            trySend(Resource.Loading)
            val registration = addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(Resource.Error(errorMessage, error))
                } else if (snapshot != null) {
                    trySend(Resource.Success(transform(snapshot.documents)))
                }
            }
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
                        // Snapshot of the estimate. Completion records the final share.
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
            val error = e.findBookingException() ?: when {
                e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    BookingException.ReservationDenied()
                else -> e
            }
            Result.failure(error)
        }
    }

    override suspend fun updateRideLifecycle(
        rideId: String,
        action: RideLifecycleAction,
        distanceKm: Double?
    ): Result<Unit> {
        val payload = buildMap<String, Any> {
            put("rideId", rideId)
            put("action", action.name)
            if (distanceKm != null) put("distanceKm", distanceKm)
        }
        return callRideFunction("updateRideLifecycle", payload, "Could not update the ride. Try again.")
    }

    override suspend fun updateRidePayment(
        rideId: String,
        riderId: String,
        action: RidePaymentAction
    ): Result<Unit> = callRideFunction(
        "updateRidePayment",
        mapOf("rideId" to rideId, "riderId" to riderId, "action" to action.name),
        "Could not update payment status. Try again."
    )

    private suspend fun callRideFunction(
        function: String,
        payload: Map<String, Any>,
        failureMessage: String
    ): Result<Unit> = try {
        FirebaseFunctions.getInstance().getHttpsCallable(function).call(payload).await()
        Result.success(Unit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: FirebaseFunctionsException) {
        val message = when (error.code) {
            FirebaseFunctionsException.Code.INVALID_ARGUMENT,
            FirebaseFunctionsException.Code.FAILED_PRECONDITION,
            FirebaseFunctionsException.Code.PERMISSION_DENIED,
            FirebaseFunctionsException.Code.NOT_FOUND -> error.message
            else -> null
        }
        Result.failure(IllegalStateException(message ?: failureMessage, error))
    } catch (error: IllegalStateException) {
        Result.failure(IllegalStateException(failureMessage, error))
    } catch (error: Exception) {
        Result.failure(IllegalStateException(failureMessage, error))
    }

    private fun bookingRef(firestore: FirebaseFirestore, rideId: String, passengerId: String) =
        firestore.collection(RIDES).document(rideId).collection(BOOKINGS).document(passengerId)

    private fun Throwable.findBookingException(): BookingException? =
        generateSequence(this) { it.cause }.filterIsInstance<BookingException>().firstOrNull()

    companion object {
        const val RIDES = "rides"
        const val BOOKINGS = "bookings"
        private const val MAX_IDS_PER_QUERY = 30
        private const val FIREBASE_MISSING_MESSAGE =
            "Firebase is not configured. Place google-services.json inside app/ and rebuild."
    }
}
