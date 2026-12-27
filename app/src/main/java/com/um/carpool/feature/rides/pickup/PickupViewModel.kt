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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.feature.cost_safety.data.EmergencySOSManager
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    private val location = EmergencySOSManager(context.applicationContext)
    private val locationClient = LocationServices.getFusedLocationProviderClient(context.applicationContext)
    val userId: String = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    private val state = MutableStateFlow(PickupUiState())
    val uiState = state.asStateFlow()
    private var poll: Job? = null
    private var session: String? = null
    private var starting = false
    private var lastFix: Location? = null
    private var locationUpdates: LocationCallback? = null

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
        if (oldSession != null && FirebaseAuth.getInstance().currentUser?.uid == userId) {
            // Dispatch even if navigation is about to clear the ViewModel. The server
            // only ends this session, and unreadable stale fixes expire if offline.
            send("STOP", mapOf("session" to oldSession))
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
                PickupPerson(id, data["name"] as? String ?: "Ride participant", data["checkedIn"] == true,
                    position, (data["updatedAt"] as? Number)?.toLong())
            }
            state.update { it.copy(people = people, canShare = canShare, statusMessage = null) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (active != session || starting) return
            stopSharing()
            state.update { value ->
                value.copy(canShare = false, people = value.people.map { it.copy(point = null) },
                    statusMessage = "Live locations unavailable")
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
                state.update { it.copy(actionError = (error as? FirebaseFunctionsException)
                    ?.takeIf { failure -> failure.code == FirebaseFunctionsException.Code.FAILED_PRECONDITION }
                    ?.message ?: "Could not update pickup. Try again.") }
            } finally {
                state.update { it.copy(working = false) }
            }
        }
    }

    private suspend fun call(action: String, fields: Map<String, Any> = emptyMap()): Map<*, *> {
        check(userId.isNotEmpty() && FirebaseAuth.getInstance().currentUser?.uid == userId) {
            "Sign in again to open this pickup."
        }
        return withTimeoutOrNull(6_000) { send(action, fields).await().getData() as? Map<*, *> }
            ?: error("Pickup request timed out.")
    }

    private fun send(action: String, fields: Map<String, Any>) =
        FirebaseFunctions.getInstance().getHttpsCallable("updatePickup")
            .call(fields + mapOf("rideId" to rideId, "action" to action))

    private fun PickupPoint.payload() = mapOf("latitude" to latitude, "longitude" to longitude)
}
