package com.um.carpool.feature.rides.pickup

import android.content.Context
import android.location.Location
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.feature.cost_safety.data.EmergencySOSManager
import com.um.carpool.feature.rides.booking.data.BookingRepositoryImpl
import com.um.carpool.feature.rides.feed.data.RideDocumentMapper
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal data class PickupPerson(
    val id: String,
    val name: String,
    val checkedIn: Boolean,
    val point: PickupPoint?,
    val updatedAt: Long?
)

internal data class PickupUiState(
    val people: List<PickupPerson> = emptyList(),
    val canShare: Boolean = false,
    val sharing: Boolean = false,
    val working: Boolean = false,
    val checkingInPassengerId: String? = null,
    val statusMessage: String? = null,
    val actionError: String? = null
)

internal class PickupViewModel(private val rideId: String, context: Context) : ViewModel() {
    private val appContext = context.applicationContext
    private val location = EmergencySOSManager(appContext)
    private val locationClient = LocationServices.getFusedLocationProviderClient(appContext)
    val userId: String = if (FirebaseApp.getApps(appContext).isEmpty()) {
        ""
    } else {
        FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    }
    private val state = MutableStateFlow(PickupUiState())
    val uiState = state.asStateFlow()
    private var poll: Job? = null
    private var session: String? = null
    private var starting = false
    private var lastFix: Location? = null
    private var locationUpdates: LocationCallback? = null

    @Volatile
    private var useFirestoreFallback = false

    fun open() {
        if (poll?.isActive == true) return
        poll = viewModelScope.launch {
            while (isActive) {
                if (!starting) refresh()
                delay(4_000)
            }
        }
    }

    fun close() {
        poll?.cancel()
        poll = null
        stopSharing()
        state.update { it.copy(people = emptyList(), canShare = false) }
    }

    fun hasLocationPermission() = location.canLocate()

    suspend fun currentPickupPoint(): PickupPoint? =
        location.currentPosition()?.point?.let { PickupPoint.from(it.latitude, it.longitude) }

    fun startSharing() {
        if (poll?.isActive != true || !state.value.canShare || session != null || !location.canLocate()) return
        val newSession = UUID.randomUUID().toString()
        session = newSession
        starting = true
        perform {
            try {
                call("BEGIN", mapOf("session" to newSession))
                if (session == newSession) {
                    subscribeToLocation(newSession)
                    state.update { it.copy(sharing = true) }
                }
            } finally {
                if (!state.value.sharing && session == newSession) stopSharing()
                if (session == newSession || session == null) starting = false
            }
        }
    }

    fun stopSharing() {
        val oldSession = session
        session = null
        starting = false
        locationUpdates?.let { locationClient.removeLocationUpdates(it) }
        locationUpdates = null
        lastFix = null
        state.update { value ->
            value.copy(sharing = false, people = value.people.map { person ->
                if (person.id == userId) person.copy(point = null) else person
            })
        }
        if (oldSession != null && FirebaseApp.getApps(appContext).isNotEmpty() &&
            FirebaseAuth.getInstance().currentUser?.uid == userId
        ) {
            // Dispatch even if navigation is about to clear the ViewModel. The server
            // only ends this session, and unreadable stale fixes expire if offline.
            if (useFirestoreFallback) {
                stopSharingDirectly()
            } else {
                send("STOP", mapOf("session" to oldSession)).addOnFailureListener { err ->
                    if (err.isCallableMissing()) {
                        useFirestoreFallback = true
                        stopSharingDirectly()
                    }
                }
            }
        }
    }

    private fun stopSharingDirectly() {
        if (userId.isBlank() || FirebaseApp.getApps(appContext).isEmpty()) return
        cleanupScope.launch {
            runCatching {
                FirebaseFirestore.getInstance()
                    .collection(RIDES)
                    .document(rideId)
                    .collection(PICKUP_LOCATIONS)
                    .document(userId)
                    .delete()
                    .await()
            }
        }
    }

    fun savePin(point: PickupPoint, onSaved: () -> Unit) = perform {
        call("SET_PIN", mapOf("point" to point.payload()))
        onSaved()
    }

    fun checkIn(passengerId: String) {
        if (state.value.working || state.value.checkingInPassengerId != null) return
        state.update { it.copy(checkingInPassengerId = passengerId) }
        perform {
            try {
                call("CHECK_IN", mapOf("passengerId" to passengerId))
                state.update { value ->
                    value.copy(people = value.people.map {
                        if (it.id == passengerId) it.copy(checkedIn = true, point = null) else it
                    })
                }
            } finally {
                state.update { it.copy(checkingInPassengerId = null) }
            }
        }
    }

    @Suppress("MissingPermission") // Only reached after the foreground permission check in startSharing.
    private fun subscribeToLocation(activeSession: String) {
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                if (session == activeSession) lastFix = result.lastLocation
            }
        }
        locationUpdates = callback
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000)
            .setMaxUpdateAgeMillis(0)
            .build()
        locationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener {
                if (session == activeSession) {
                    stopSharing()
                    state.update { it.copy(actionError = "Your location is unavailable.") }
                }
            }
    }

    private suspend fun refresh() {
        val active = session
        try {
            val point = lastFix?.takeIf {
                SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 12_000_000_000L
            }?.let { PickupPoint.from(it.latitude, it.longitude) }
            if (active != session || starting) return
            val result = if (active == null) call("READ") else {
                val fields = buildMap {
                    put("session", active)
                    point?.let { put("point", it.payload()) }
                }
                call("UPDATE", fields)
            }
            if (active != session || starting) return
            val canShare = result["canShare"] == true
            if (active != null && result["sharing"] != true) stopSharing()
            val people = (result["people"] as? List<*>).orEmpty().mapNotNull { item ->
                val data = item as? Map<*, *> ?: return@mapNotNull null
                val id = data["id"] as? String ?: return@mapNotNull null
                val coordinates = data["point"] as? Map<*, *>
                val position = if (id != userId || session != null) PickupPoint.from(
                    (coordinates?.get("latitude") as? Number)?.toDouble(),
                    (coordinates?.get("longitude") as? Number)?.toDouble()
                ) else null
                PickupPerson(
                    id,
                    data["name"] as? String ?: "Ride participant",
                    data["checkedIn"] == true,
                    position,
                    (data["updatedAt"] as? Number)?.toLong()
                )
            }
            state.update { it.copy(people = people, canShare = canShare, statusMessage = null) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (active != session || starting) return
            stopSharing()
            state.update { value ->
                value.copy(
                    canShare = false,
                    people = value.people.map { it.copy(point = null) },
                    statusMessage = "Live locations unavailable"
                )
            }
        }
    }

    private fun perform(action: suspend () -> Unit) {
        state.update { it.copy(working = true, actionError = null) }
        viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val preconditionMsg = (error as? PickupPreconditionException)?.message
                    ?: (error as? FirebaseFunctionsException)
                        ?.takeIf { failure -> failure.code == FirebaseFunctionsException.Code.FAILED_PRECONDITION }
                        ?.message
                state.update { it.copy(actionError = preconditionMsg ?: "Could not update pickup. Try again.") }
            } finally {
                state.update { it.copy(working = false) }
            }
        }
    }

    private suspend fun call(action: String, fields: Map<String, Any> = emptyMap()): Map<*, *> {
        check(
            userId.isNotEmpty() && FirebaseApp.getApps(appContext).isNotEmpty() &&
                FirebaseAuth.getInstance().currentUser?.uid == userId
        ) {
            "Sign in again to open this pickup."
        }
        if (!useFirestoreFallback) {
            try {
                val response = withTimeoutOrNull(6_000) {
                    send(action, fields).await().getData() as? Map<*, *>
                }
                if (response != null) return response
                error("Pickup request timed out.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error.isCallableMissing()) {
                    useFirestoreFallback = true
                } else {
                    throw error
                }
            }
        }
        return withTimeoutOrNull(8_000) { directPickupAction(action, fields) }
            ?: error("Pickup request timed out.")
    }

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

    private suspend fun directPickupAction(action: String, fields: Map<String, Any>): Map<String, Any?> {
        refreshAuthTokenIfUnverified()
        val firestore = FirebaseFirestore.getInstance()
        val rideRef = firestore.collection(RIDES).document(rideId)
        val locationsRef = rideRef.collection(PICKUP_LOCATIONS)
        val ownLocationRef = locationsRef.document(userId)
        val pinRef = rideRef.collection(BookingRepositoryImpl.PICKUP).document(BookingRepositoryImpl.PICKUP_DETAILS_DOC)

        if (action == "STOP") {
            runCatching { ownLocationRef.delete().await() }
            return emptyMap()
        }

        if (action == "SET_PIN") {
            val rawPoint = fields["point"] as? Map<*, *>
            val pin = PickupPoint.from(
                (rawPoint?.get("latitude") as? Number)?.toDouble(),
                (rawPoint?.get("longitude") as? Number)?.toDouble()
            ) ?: throw PickupPreconditionException("Choose a valid pickup location.")

            firestore.runTransaction { transaction ->
                val trip = transaction.get(rideRef)
                if (!trip.exists()) throw PickupPreconditionException("This ride is no longer available.")
                if (trip.getString("driverId") != userId) {
                    throw PickupPreconditionException("Only the driver can do that.")
                }
                val status = trip.getString("status") ?: "OPEN"
                if (status != "OPEN" && status != "FULL") {
                    throw PickupPreconditionException("Pickup has ended for this ride.")
                }
                transaction.set(pinRef, pin.payload())
                // Remove the public copy that older app versions saved on the ride.
                if (trip.contains("pickupLocation")) {
                    transaction.update(rideRef, mapOf("pickupLocation" to FieldValue.delete()))
                }
            }.await()
            return emptyMap()
        }

        if (action == "CHECK_IN") {
            val passengerId = (fields["passengerId"] as? String)?.trim().orEmpty()
            if (passengerId.isBlank()) throw PickupPreconditionException("Choose a valid passenger.")
            val bookingsSnap = rideRef.collection(BOOKINGS).limit(6).get().await()
            val pendingBefore = bookingsSnap.documents.count { it.getTimestamp("checkedInAt") == null }
            val passengerBookingRef = rideRef.collection(BOOKINGS).document(passengerId)

            firestore.runTransaction { transaction ->
                val trip = transaction.get(rideRef)
                val passengerSnap = transaction.get(passengerBookingRef)
                if (!trip.exists()) throw PickupPreconditionException("This ride is no longer available.")
                if (trip.getString("driverId") != userId) {
                    throw PickupPreconditionException("Only the driver can do that.")
                }
                val status = trip.getString("status") ?: "OPEN"
                if ((status != "OPEN" && status != "FULL") ||
                    !passengerSnap.exists() ||
                    passengerSnap.getTimestamp("checkedInAt") != null
                ) {
                    throw PickupPreconditionException("This passenger can no longer be checked in.")
                }
                transaction.update(passengerBookingRef, mapOf("checkedInAt" to FieldValue.serverTimestamp()))
                transaction.delete(locationsRef.document(passengerId))
                if (pendingBefore <= 1) {
                    transaction.delete(ownLocationRef)
                }
            }.await()
            return emptyMap()
        }

        // READ, BEGIN, UPDATE
        val trip = rideRef.get().await()
        if (!trip.exists()) throw PickupPreconditionException("This ride is no longer available.")
        val driverId = trip.getString("driverId").orEmpty()
        val isDriver = userId == driverId
        val status = trip.getString("status") ?: "OPEN"
        val beforeStart = status == "OPEN" || status == "FULL"

        val bookings: List<DocumentSnapshot> = if (isDriver) {
            rideRef.collection(BOOKINGS).limit(6).get().await().documents
        } else {
            val ownBooking = rideRef.collection(BOOKINGS).document(userId).get().await()
            if (!ownBooking.exists()) {
                throw PickupPreconditionException("Your booking is no longer active.")
            }
            listOf(ownBooking)
        }

        val pending = bookings.filter { it.getTimestamp("checkedInAt") == null }
        val pin = if (beforeStart) RideDocumentMapper.pickupPoint(pinRef.get().await().data) else null
        val canShare = beforeStart && pending.isNotEmpty() && pin != null

        if (action == "BEGIN" && !canShare) {
            throw PickupPreconditionException("Location sharing is unavailable for this pickup.")
        }

        data class ParticipantRow(val id: String, val name: String, val checkedIn: Boolean)

        val participants = if (!beforeStart) {
            emptyList()
        } else {
            listOf(
                ParticipantRow(
                    id = driverId,
                    name = trip.getString("driverName").orEmpty().ifBlank { "Driver" },
                    checkedIn = false
                )
            ) + bookings.map { record ->
                ParticipantRow(
                    id = record.id,
                    name = record.getString("riderName").orEmpty().ifBlank { "Passenger" },
                    checkedIn = record.getTimestamp("checkedInAt") != null
                )
            }
        }

        val readableIds = if (canShare) participants.filter { !it.checkedIn }.map { it.id } else emptyList()
        val positions = buildMap<String, DocumentSnapshot> {
            for (personId in readableIds) {
                val snap = runCatching { locationsRef.document(personId).get().await() }.getOrNull()
                if (snap != null && snap.exists()) put(personId, snap)
            }
        }

        val now = System.currentTimeMillis()
        val sessionArg = fields["session"] as? String
        val ownDoc = positions[userId]
        val activeSession = ownDoc != null &&
            ownDoc.getString("session") == sessionArg &&
            (ownDoc.getTimestamp("expiresAt")?.toDate()?.time ?: 0L) > now

        val rawPoint = fields["point"] as? Map<*, *>
        val freshPoint = PickupPoint.from(
            (rawPoint?.get("latitude") as? Number)?.toDouble(),
            (rawPoint?.get("longitude") as? Number)?.toDouble()
        )

        val writingLocation = sessionArg != null && canShare &&
            (action == "BEGIN" || (action == "UPDATE" && activeSession))
        if (writingLocation) {
            ownLocationRef.set(
                mapOf(
                    "session" to sessionArg,
                    "point" to if (action == "UPDATE" && freshPoint != null) freshPoint.payload() else null,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "expiresAt" to Timestamp(Date(now + LOCATION_LIFETIME_MS))
                )
            ).await()
        }

        return mapOf(
            "canShare" to canShare,
            "sharing" to writingLocation,
            "people" to participants.map { person ->
                val record = positions[person.id]
                val notExpired = (record?.getTimestamp("expiresAt")?.toDate()?.time ?: 0L) > now
                val savedPoint = if (notExpired) record?.get("point") as? Map<*, *> else null
                val changed = person.id == userId && writingLocation
                val effectivePoint = if (changed) {
                    if (action == "UPDATE" && freshPoint != null) freshPoint.payload() else null
                } else {
                    savedPoint
                }
                val effectiveUpdatedAt = if (changed) {
                    now
                } else {
                    record?.getTimestamp("updatedAt")?.toDate()?.time
                }
                mapOf(
                    "id" to person.id,
                    "name" to person.name,
                    "checkedIn" to person.checkedIn,
                    "point" to effectivePoint,
                    "updatedAt" to effectiveUpdatedAt
                )
            }
        )
    }

    private fun Throwable.isCallableMissing(): Boolean {
        val fnError = generateSequence(this) { it.cause }
            .filterIsInstance<FirebaseFunctionsException>()
            .firstOrNull() ?: return false
        return fnError.code == FirebaseFunctionsException.Code.NOT_FOUND ||
            fnError.code == FirebaseFunctionsException.Code.UNIMPLEMENTED
    }

    private class PickupPreconditionException(message: String) : Exception(message)

    private fun send(action: String, fields: Map<String, Any>) =
        FirebaseFunctions.getInstance().getHttpsCallable("updatePickup")
            .call(fields + mapOf("rideId" to rideId, "action" to action))

    private fun PickupPoint.payload() = mapOf("latitude" to latitude, "longitude" to longitude)

    companion object {
        private const val RIDES = "rides"
        private const val BOOKINGS = "bookings"
        private const val PICKUP_LOCATIONS = "pickupLocations"
        private const val LOCATION_LIFETIME_MS = 25_000L
        private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
