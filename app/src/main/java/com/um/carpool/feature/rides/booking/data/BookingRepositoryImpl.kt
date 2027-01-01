package com.um.carpool.feature.rides.booking.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.core.model.RideVehicle
import com.um.carpool.feature.auth.domain.model.CampusCatalog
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
import java.util.Date
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class BookingRepositoryImpl(
    private val appContext: Context,
    private val firestoreProvider: () -> FirebaseFirestore? = {
        if (FirebaseApp.getApps(appContext).isEmpty()) null else FirebaseFirestore.getInstance()
    }
) : BookingRepository, MyRidesRepository, RideLifecycleRepository, RidePaymentRepository {

    @Volatile
    private var functionsUnavailable: Boolean = false

    private fun requireFirestore(): FirebaseFirestore =
        checkNotNull(firestoreProvider()) { FIREBASE_MISSING_MESSAGE }

    private fun currentAuthUid(): String? =
        if (FirebaseApp.getApps(appContext).isEmpty()) null else FirebaseAuth.getInstance().currentUser?.uid

    private suspend fun refreshAuthTokenIfUnverified() {
        if (FirebaseApp.getApps(appContext).isEmpty()) return
        runCatching {
            val user = FirebaseAuth.getInstance().currentUser ?: return
            val cached = user.getIdToken(false).await()
            if (cached.claims["email_verified"] != true) {
                user.getIdToken(true).await()
            }
        }
    }

    override suspend fun postRide(draft: RideDraft): Result<String> = runCatching {
        refreshAuthTokenIfUnverified()
        val firestore = requireFirestore()
        val rideRef = firestore.collection(RIDES).document()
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
            val model = draft.vehicleModel.trim()
            val plate = draft.vehiclePlate.trim()
            if (model.isNotBlank() || plate.isNotBlank()) {
                val batch = firestore.batch()
                batch.set(rideRef, data)
                batch.set(
                    vehicleDetailsRef(firestore, rideRef.id),
                    mapOf("model" to model, "licensePlate" to plate)
                )
                batch.commit().await()
            } else {
                rideRef.set(data).await()
            }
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

    override fun observePickupPin(rideId: String): Flow<PickupPoint?> = callbackFlow {
        val firestore = firestoreProvider()
        if (firestore == null) {
            trySend(null)
            close()
            return@callbackFlow
        }

        val registration = firestore.collection(RIDES).document(rideId)
            .collection(PICKUP).document(PICKUP_DETAILS_DOC)
            .addSnapshotListener { snapshot, _ -> trySend(RideDocumentMapper.pickupPoint(snapshot?.data)) }
        awaitClose { registration.remove() }
    }

    override fun observeCheckedInCount(rideId: String): Flow<Int?> {
        val firestore = firestoreProvider() ?: return flowOf(null)
        return firestore.collection(RIDES).document(rideId).collection(BOOKINGS)
            .observeDocuments { bookings -> bookings.count { it.getTimestamp("checkedInAt") != null } }
            .map { it.dataOrNull() }
    }

    override suspend fun getRideVehicle(rideId: String): Result<RideVehicle?> {
        if (!functionsUnavailable && FirebaseApp.getApps(appContext).isNotEmpty()) {
            try {
                val data = FirebaseFunctions.getInstance().getHttpsCallable("getRideVehicle")
                    .call(mapOf("rideId" to rideId)).await().getData() as? Map<*, *>
                val model = (data?.get("model") as? String).orEmpty().trim()
                val plate = (data?.get("licensePlate") as? String).orEmpty().trim()
                return Result.success(RideVehicle(model, plate).takeIf { model.isNotBlank() || plate.isNotBlank() })
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error.isCallableMissing()) {
                    functionsUnavailable = true
                } else {
                    return getRideVehicleDirectly(rideId)
                }
            }
        }
        return getRideVehicleDirectly(rideId)
    }

    private suspend fun getRideVehicleDirectly(rideId: String): Result<RideVehicle?> = try {
        val firestore = firestoreProvider()
            ?: return Result.failure(IllegalStateException(FIREBASE_MISSING_MESSAGE))
        refreshAuthTokenIfUnverified()
        val detailsRef = vehicleDetailsRef(firestore, rideId)
        val detailsSnap = runCatching { detailsRef.get().await() }.getOrNull()
        if (detailsSnap != null && detailsSnap.exists()) {
            val model = detailsSnap.getString("model").orEmpty().trim()
            val plate = detailsSnap.getString("licensePlate").orEmpty().trim()
            Result.success(RideVehicle(model, plate).takeIf { model.isNotBlank() || plate.isNotBlank() })
        } else {
            // Backfill for rides posted before vehicle details were stored alongside the ride.
            val uid = currentAuthUid()
            val rideSnap = firestore.collection(RIDES).document(rideId).get().await()
            if (uid != null && rideSnap.exists() && rideSnap.getString("driverId") == uid &&
                rideSnap.getString("status") != RideStatus.CANCELLED.name
            ) {
                val userSnap = firestore.collection(USERS).document(uid).get().await()
                val vehicleMap = userSnap.get("vehicleInfo") as? Map<*, *>
                val model = (vehicleMap?.get("model") as? String).orEmpty().trim()
                val plate = ((vehicleMap?.get("licensePlate") ?: vehicleMap?.get("plate")) as? String)
                    .orEmpty().trim()
                val vehicle = RideVehicle(model, plate).takeIf { model.isNotBlank() || plate.isNotBlank() }
                if (vehicle != null) {
                    runCatching {
                        detailsRef.set(mapOf("model" to vehicle.model, "licensePlate" to vehicle.licensePlate)).await()
                    }
                }
                Result.success(vehicle)
            } else {
                Result.success(null)
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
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

    override suspend fun reserveSeat(
        rideId: String,
        passengerId: String,
        passengerName: String
    ): Result<String> = reserveSeat(rideId, passengerId, passengerName, "")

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
        passengerName: String,
        passengerFaculty: String
    ): Result<String> {
        val firestore = firestoreProvider()
            ?: return Result.failure(IllegalStateException(FIREBASE_MISSING_MESSAGE))
        if (passengerId.isBlank()) return Result.failure(BookingException.NotSignedIn())
        refreshAuthTokenIfUnverified()

        val rideRef = firestore.collection(RIDES).document(rideId)
        // The booking ID is the passenger's uid, so one rider can hold at most one
        // seat per ride and the transaction can check for it with a single read.
        val bookingRef = bookingRef(firestore, rideId, passengerId)
        val validFaculty = passengerFaculty.trim().takeIf { it in CampusCatalog.FACULTIES }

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
                val bookingData = mutableMapOf<String, Any>(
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
                if (validFaculty != null) bookingData["riderFaculty"] = validFaculty
                transaction.set(bookingRef, bookingData)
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
        if (!functionsUnavailable) {
            val payload = buildMap<String, Any> {
                put("rideId", rideId)
                put("action", action.name)
                if (distanceKm != null) put("distanceKm", distanceKm)
            }
            val result = callRideFunction("updateRideLifecycle", payload, "Could not update the ride. Try again.")
            if (!result.isFunctionNotFound()) {
                return result
            }
            functionsUnavailable = true
        }
        return when (action) {
            RideLifecycleAction.CANCEL_RIDE -> cancelRideDirectly(rideId)
            RideLifecycleAction.CANCEL_BOOKING -> cancelBookingDirectly(rideId)
            RideLifecycleAction.START -> startRideDirectly(rideId)
            RideLifecycleAction.COMPLETE -> completeRideDirectly(rideId, distanceKm)
        }
    }

    private suspend fun cancelRideDirectly(rideId: String): Result<Unit> = runDirectAction(
        defaultMessage = "Could not update the ride. Try again.",
        permissionMessage = "Only this ride’s driver can update its status."
    ) { firestore, _ ->
        val rideRef = firestore.collection(RIDES).document(rideId)
        val pickupDocs = runCatching { rideRef.collection(PICKUP_LOCATIONS).limit(7).get().await().documents }
            .getOrDefault(emptyList())
        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(rideRef)
            if (!snapshot.exists()) {
                throw DirectActionException("This ride is no longer available.")
            }
            val status = snapshot.getString("status") ?: RideStatus.OPEN.name
            if (status == RideStatus.CANCELLED.name) {
                return@runTransaction
            }
            if (status != RideStatus.OPEN.name && status != RideStatus.FULL.name) {
                throw DirectActionException("You can only cancel a ride before it starts.")
            }
            pickupDocs.forEach { transaction.delete(it.reference) }
            transaction.update(
                rideRef,
                mapOf(
                    "status" to RideStatus.CANCELLED.name,
                    "availableSeats" to 0,
                    "cancelledAt" to FieldValue.serverTimestamp()
                )
            )
        }.await()
    }

    private suspend fun cancelBookingDirectly(rideId: String): Result<Unit> = runDirectAction(
        defaultMessage = "Could not cancel this booking. Try again.",
        permissionMessage = "You cannot cancel this booking."
    ) { firestore, uid ->
        val rideRef = firestore.collection(RIDES).document(rideId)
        val myBookingRef = bookingRef(firestore, rideId, uid)
        val myPickupLocationRef = rideRef.collection(PICKUP_LOCATIONS).document(uid)
        firestore.runTransaction { transaction ->
            val rideSnap = transaction.get(rideRef)
            val bookingSnap = transaction.get(myBookingRef)
            if (!rideSnap.exists()) {
                throw DirectActionException("This ride is no longer available.")
            }
            if (rideSnap.getString("driverId") == uid) {
                throw DirectActionException("Choose Cancel ride for your own offer.")
            }
            val status = rideSnap.getString("status") ?: RideStatus.OPEN.name
            if (status != RideStatus.OPEN.name && status != RideStatus.FULL.name) {
                throw DirectActionException(
                    if (status == RideStatus.CANCELLED.name) {
                        "The driver has already cancelled this ride."
                    } else {
                        "Bookings can only be cancelled before the ride starts."
                    }
                )
            }
            if (!bookingSnap.exists()) return@runTransaction

            val availableSeats = rideSnap.getLong("availableSeats")?.toInt()
            val totalSeats = rideSnap.getLong("totalSeats")?.toInt()
            if (availableSeats == null || totalSeats == null || availableSeats < 0 || availableSeats >= totalSeats) {
                throw DirectActionException("This ride has an invalid seat count.")
            }
            transaction.delete(myPickupLocationRef)
            transaction.delete(myBookingRef)
            transaction.update(
                rideRef,
                mapOf(
                    "availableSeats" to (availableSeats + 1),
                    "status" to RideStatus.OPEN.name
                )
            )
        }.await()
    }

    private suspend fun startRideDirectly(rideId: String): Result<Unit> = runDirectAction(
        defaultMessage = "Could not start the ride. Try again.",
        permissionMessage = "Only this ride’s driver can update its status."
    ) { firestore, uid ->
        val rideRef = firestore.collection(RIDES).document(rideId)
        repeat(3) { attempt ->
            val bookingDocs = rideRef.collection(BOOKINGS).limit(7).get().await().documents
            val pickupDocs = runCatching { rideRef.collection(PICKUP_LOCATIONS).limit(7).get().await().documents }
                .getOrDefault(emptyList())
            val retryNeeded = firestore.runTransaction { transaction ->
                val rideSnap = transaction.get(rideRef)
                if (!rideSnap.exists()) {
                    throw DirectActionException("This ride is no longer available.")
                }
                if (rideSnap.getString("driverId") != uid) {
                    throw DirectActionException("Only this ride’s driver can update its status.")
                }
                val status = rideSnap.getString("status") ?: RideStatus.OPEN.name
                if (status == RideStatus.IN_PROGRESS.name) return@runTransaction false
                if (status != RideStatus.OPEN.name && status != RideStatus.FULL.name) {
                    throw DirectActionException("This ride can no longer be started.")
                }
                val txBookings = bookingDocs.map { transaction.get(it.reference) }.filter { it.exists() }
                val totalSeats = rideSnap.getLong("totalSeats")?.toInt() ?: 0
                val availableSeats = rideSnap.getLong("availableSeats")?.toInt() ?: 0
                val expectedBookings = (totalSeats - availableSeats).coerceAtLeast(0)
                if (txBookings.size != expectedBookings && attempt < 2) {
                    return@runTransaction true
                }
                val checkedInCount = txBookings.count { it.getTimestamp("checkedInAt") != null }
                if (checkedInCount == 0) {
                    throw DirectActionException("Check in at least one passenger before starting the ride.")
                }
                pickupDocs.forEach { transaction.delete(it.reference) }
                transaction.update(
                    rideRef,
                    mapOf(
                        "status" to RideStatus.IN_PROGRESS.name,
                        "startedAt" to FieldValue.serverTimestamp(),
                        "checkedInPassengerCount" to checkedInCount
                    )
                )
                false
            }.await()
            if (!retryNeeded) return@runDirectAction
        }
    }

    private data class CompletedCarbonContext(
        val driverFaculty: String?,
        val checkedInPassengers: List<Pair<String, String?>>
    )

    private suspend fun completeRideDirectly(rideId: String, distanceKm: Double?): Result<Unit> = runDirectAction(
        defaultMessage = "Could not complete the ride. Try again.",
        permissionMessage = "Only this ride’s driver can update its status."
    ) { firestore, uid ->
        if (distanceKm == null || !distanceKm.isFinite() ||
            (distanceKm * 192.0).roundToLong() <= 0L || distanceKm > 9_999_999.999
        ) {
            throw DirectActionException("Enter a valid positive road distance in kilometres.")
        }

        val rideRef = firestore.collection(RIDES).document(rideId)
        val driverUserRef = firestore.collection(USERS).document(uid)
        val bookingDocs = rideRef.collection(BOOKINGS).limit(7).get().await().documents

        val carbonContext = firestore.runTransaction { transaction ->
            val rideSnap = transaction.get(rideRef)
            val driverSnap = transaction.get(driverUserRef)
            val txBookings = bookingDocs.map { transaction.get(it.reference) }.filter { it.exists() }

            if (!rideSnap.exists()) {
                throw DirectActionException("This ride is no longer available.")
            }
            if (rideSnap.getString("driverId") != uid) {
                throw DirectActionException("Only this ride’s driver can update its status.")
            }
            val status = rideSnap.getString("status") ?: RideStatus.OPEN.name
            if (status == RideStatus.COMPLETED.name) {
                return@runTransaction null
            }
            if (status != RideStatus.IN_PROGRESS.name) {
                throw DirectActionException("Start the ride before completing it.")
            }
            if (txBookings.size > 6 || txBookings.any { it.id == uid }) {
                throw DirectActionException("This ride has invalid booking records.")
            }

            val tollsRm = rideSnap.getDouble("tollsRm") ?: 0.0
            if (!tollsRm.isFinite() || tollsRm < 0.0 || tollsRm > 9_999_999.99) {
                throw DirectActionException("The saved toll amount is invalid.")
            }

            val originFaculty = rideSnap.getString("originFaculty")?.takeIf { it in CampusCatalog.FACULTIES }
            val checkedIn = txBookings.filter { it.getTimestamp("checkedInAt") != null }
            val fuelCents = ((distanceKm * 1000.0).roundToLong() / 40.0).roundToLong()
            val totalCents = fuelCents + (tollsRm * 100.0).roundToLong()
            val finalShareRm = (totalCents.toDouble() / (checkedIn.size + 1)).roundToLong() / 100.0

            transaction.update(
                rideRef,
                mapOf(
                    "status" to RideStatus.COMPLETED.name,
                    "completedAt" to FieldValue.serverTimestamp(),
                    "finalShareRm" to finalShareRm,
                    "checkedInPassengerCount" to checkedIn.size
                )
            )
            for (booking in txBookings) {
                if (booking.getTimestamp("checkedInAt") != null) {
                    transaction.update(booking.reference, mapOf("calculatedShareRm" to finalShareRm))
                } else {
                    transaction.update(
                        booking.reference,
                        mapOf(
                            "calculatedShareRm" to 0.0,
                            "paymentStatus" to RidePaymentStatus.NO_SHOW.name
                        )
                    )
                }
            }

            val driverFaculty = driverSnap.getString("faculty")?.takeIf { it in CampusCatalog.FACULTIES }
                ?: originFaculty
            val passengerFaculties = checkedIn.map { booking ->
                val fac = booking.getString("riderFaculty")?.takeIf { it in CampusCatalog.FACULTIES }
                    ?: originFaculty
                booking.id to fac
            }
            CompletedCarbonContext(driverFaculty = driverFaculty, checkedInPassengers = passengerFaculties)
        }.await()

        if (carbonContext != null && carbonContext.checkedInPassengers.isNotEmpty()) {
            creditCarbonDirectly(firestore, rideId, uid, distanceKm, carbonContext)
        }
    }

    private suspend fun creditCarbonDirectly(
        firestore: FirebaseFirestore,
        rideId: String,
        driverUid: String,
        distanceKm: Double,
        context: CompletedCarbonContext
    ) {
        val passengers = context.checkedInPassengers
        if (passengers.isEmpty() || passengers.size > 6) return
        val totalGramsLong = (distanceKm * 192.0 * passengers.size).roundToLong()
        if (totalGramsLong <= 0L || totalGramsLong > 500_000L) return
        val totalGrams = totalGramsLong.toInt()

        val participants = (listOf(driverUid to context.driverFaculty) + passengers)
            .distinctBy { it.first }
            .sortedBy { it.first }
        if (participants.size < 2) return

        val share = totalGrams / participants.size
        val remainder = totalGrams % participants.size
        val allocations = participants.mapIndexed { index, (participantUid, faculty) ->
            Triple(participantUid, faculty, share + if (index < remainder) 1 else 0)
        }

        val receiptRef = firestore.collection(CARBON_RECEIPTS).document(rideId)
        runCatching {
            firestore.runTransaction { transaction ->
                transaction.set(
                    receiptRef,
                    mapOf(
                        "totalGrams" to totalGrams,
                        "recordedAt" to FieldValue.serverTimestamp()
                    )
                )
                val facultyGrams = mutableMapOf<String, Int>()
                for ((participantUid, faculty, grams) in allocations) {
                    if (grams <= 0) continue
                    transaction.set(
                        firestore.collection(CARBON_USER_TOTALS).document(participantUid),
                        mapOf(
                            "uid" to participantUid,
                            "totalCo2SavedKg" to FieldValue.increment(grams / 1000.0),
                            "lastCreditedRideId" to rideId
                        ),
                        SetOptions.merge()
                    )
                    if (faculty != null && faculty in CampusCatalog.FACULTIES) {
                        facultyGrams[faculty] = (facultyGrams[faculty] ?: 0) + grams
                    }
                }
                for ((faculty, grams) in facultyGrams) {
                    if (grams <= 0) continue
                    transaction.set(
                        firestore.collection(CARBON_FACULTY_TOTALS).document(faculty),
                        mapOf(
                            "faculty" to faculty,
                            "totalCo2SavedKg" to FieldValue.increment(grams / 1000.0),
                            "lastCreditedRideId" to rideId
                        ),
                        SetOptions.merge()
                    )
                }
            }.await()
        }
    }

    override suspend fun updateRidePayment(
        rideId: String,
        riderId: String,
        action: RidePaymentAction
    ): Result<Unit> {
        if (!functionsUnavailable) {
            val result = callRideFunction(
                "updateRidePayment",
                mapOf("rideId" to rideId, "riderId" to riderId, "action" to action.name),
                "Could not update payment status. Try again."
            )
            if (!result.isFunctionNotFound()) {
                return result
            }
            functionsUnavailable = true
        }
        return updateRidePaymentDirectly(rideId, riderId, action)
    }

    private suspend fun updateRidePaymentDirectly(
        rideId: String,
        riderId: String,
        action: RidePaymentAction
    ): Result<Unit> = runDirectAction(
        defaultMessage = "Could not update payment status. Try again.",
        permissionMessage = "You cannot change this payment status."
    ) { firestore, uid ->
        val rideRef = firestore.collection(RIDES).document(rideId)
        val targetBookingRef = bookingRef(firestore, rideId, riderId)
        firestore.runTransaction { transaction ->
            val rideSnap = transaction.get(rideRef)
            val bookingSnap = transaction.get(targetBookingRef)
            if (!rideSnap.exists()) {
                throw DirectActionException("This ride is no longer available.")
            }
            val isDriver = rideSnap.getString("driverId") == uid
            if (action == RidePaymentAction.REPORT) {
                if (isDriver || riderId != uid) {
                    throw DirectActionException("You cannot change this payment status.")
                }
            } else if (!isDriver) {
                throw DirectActionException("You cannot change this payment status.")
            }

            val share = rideSnap.getDouble("finalShareRm") ?: 0.0
            if (rideSnap.getString("status") != RideStatus.COMPLETED.name || !share.isFinite() || share <= 0.0) {
                throw DirectActionException("This ride does not have a payable final fare.")
            }
            if (!bookingSnap.exists()) {
                throw DirectActionException("This booking is no longer available.")
            }

            val status = bookingSnap.getString("paymentStatus") ?: RidePaymentStatus.PENDING.name
            if (status == RidePaymentStatus.NO_SHOW.name) {
                throw DirectActionException("This passenger did not check in and has no fare to settle.")
            }
            if (status == RidePaymentStatus.CONFIRMED.name ||
                (status == RidePaymentStatus.REPORTED.name && action == RidePaymentAction.REPORT)
            ) {
                return@runTransaction
            }
            if (action == RidePaymentAction.CONFIRM && status != RidePaymentStatus.REPORTED.name) {
                throw DirectActionException("Wait for the passenger to mark the payment as paid.")
            }

            val next = if (action == RidePaymentAction.REPORT) {
                RidePaymentStatus.REPORTED.name
            } else {
                RidePaymentStatus.CONFIRMED.name
            }
            transaction.update(targetBookingRef, mapOf("paymentStatus" to next))
        }.await()
    }

    private suspend fun runDirectAction(
        defaultMessage: String,
        permissionMessage: String,
        block: suspend (FirebaseFirestore, String) -> Unit
    ): Result<Unit> {
        val firestore = firestoreProvider()
            ?: return Result.failure(IllegalStateException(FIREBASE_MISSING_MESSAGE))
        refreshAuthTokenIfUnverified()
        val uid = currentAuthUid()
            ?: return Result.failure(IllegalStateException("Sign in with a verified UM student account."))
        return try {
            block(firestore, uid)
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val directError = generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<DirectActionException>()
                .firstOrNull()
            if (directError != null) {
                Result.failure(IllegalStateException(directError.message, error))
            } else if (error is FirebaseFirestoreException) {
                val message = when (error.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> permissionMessage
                    FirebaseFirestoreException.Code.NOT_FOUND -> "This ride is no longer available."
                    else -> defaultMessage
                }
                Result.failure(IllegalStateException(message, error))
            } else {
                Result.failure(IllegalStateException(defaultMessage, error))
            }
        }
    }

    private fun Result<Unit>.isFunctionNotFound(): Boolean =
        exceptionOrNull()?.isCallableMissing() == true

    private fun Throwable.isCallableMissing(): Boolean {
        val functionsError = generateSequence(this) { it.cause }
            .filterIsInstance<FirebaseFunctionsException>()
            .firstOrNull() ?: return false
        return functionsError.code == FirebaseFunctionsException.Code.NOT_FOUND ||
            functionsError.code == FirebaseFunctionsException.Code.UNIMPLEMENTED
    }

    private class DirectActionException(message: String) : Exception(message)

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

    private fun vehicleDetailsRef(firestore: FirebaseFirestore, rideId: String) =
        firestore.collection(RIDES).document(rideId).collection(VEHICLE).document(VEHICLE_DETAILS_DOC)

    private fun Throwable.findBookingException(): BookingException? =
        generateSequence(this) { it.cause }.filterIsInstance<BookingException>().firstOrNull()

    companion object {
        const val RIDES = "rides"
        const val BOOKINGS = "bookings"
        private const val USERS = "users"
        private const val VEHICLE = "vehicle"
        private const val VEHICLE_DETAILS_DOC = "details"
        const val PICKUP = "pickup"
        const val PICKUP_DETAILS_DOC = "details"
        private const val PICKUP_LOCATIONS = "pickupLocations"
        private const val CARBON_RECEIPTS = "carbonRideReceipts"
        private const val CARBON_USER_TOTALS = "carbonUserTotals"
        private const val CARBON_FACULTY_TOTALS = "carbonFacultyTotals"
        private const val MAX_IDS_PER_QUERY = 30
        private const val FIREBASE_MISSING_MESSAGE =
            "Firebase is not configured. Place google-services.json inside app/ and rebuild."
    }
}
