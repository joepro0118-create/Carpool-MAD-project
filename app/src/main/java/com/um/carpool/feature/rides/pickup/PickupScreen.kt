package com.um.carpool.feature.rides.pickup

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.um.carpool.BuildConfig
import com.um.carpool.core.model.PickupPoint
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.core.ui.PrimaryButton
import com.um.carpool.core.ui.SectionCard
import com.um.carpool.feature.cost_safety.domain.ActiveRide
import com.um.carpool.feature.cost_safety.domain.RideMessages
import com.um.carpool.feature.rides.booking.domain.RideLifecycleAction
import com.um.carpool.feature.rides.booking.ui.BookingViewModel
import com.um.carpool.feature.rides.booking.ui.RideLifecycleDialog
import com.um.carpool.feature.rides.booking.ui.RideStatusBadge
import com.um.carpool.feature.rides.booking.ui.RideTripDetails
import com.um.carpool.feature.rides.booking.ui.RideVehicleFields
import com.um.carpool.feature.rides.booking.ui.label
import com.um.carpool.feature.rides.feed.domain.CAMPUS_ZONE
import com.um.carpool.feature.rides.feed.ui.RideRoute
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

private enum class LocationUse { PICKUP_PIN, SHARE }

private val pickupTime = DateTimeFormatter.ofPattern("h:mm:ss a", Locale.US).withZone(CAMPUS_ZONE)

internal fun pickupTimeText(epochMillis: Long): String = pickupTime.format(Instant.ofEpochMilli(epochMillis))

@Composable
internal fun PickupRoute(
    rideId: String,
    onOpenRideTools: (Ride) -> Unit,
    onTripCompleted: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val uriHandler = LocalUriHandler.current
    val booking: BookingViewModel = koinViewModel(key = rideId) { parametersOf(rideId) }
    val pickup: PickupViewModel = viewModel(key = "pickup-$rideId") { PickupViewModel(rideId, context) }
    val trip by booking.uiState.collectAsStateWithLifecycle()
    val vehicle by booking.rideVehicle.collectAsStateWithLifecycle()
    val state by pickup.uiState.collectAsStateWithLifecycle()
    val savingCheckIn = state.checkingInPassengerId != null
    val currentRide = trip.ride.dataOrNull()
    var lastRide by remember(rideId) { mutableStateOf<Ride?>(null) }
    LaunchedEffect(currentRide) { currentRide?.let { lastRide = it } }
    val ride = currentRide ?: lastRide
    if (ride?.status == RideStatus.COMPLETED) {
        LaunchedEffect(rideId) { onTripCompleted() }
        return
    }

    val pin = ride?.pickupLocation
    val beforeStart = ride?.status?.isBeforeStart == true
    val showsTrip = ride?.status == RideStatus.IN_PROGRESS
    val isParticipant = trip.isMyRide || trip.isBookedByMe
    val visibleVehicle = vehicle.takeIf { trip.canSeeVehicle }
    val canUsePickup = beforeStart && isParticipant
    val canEditPin = beforeStart && trip.isMyRide

    var screenOpen by remember { mutableStateOf(false) }
    LifecycleResumeEffect(rideId, canUsePickup) {
        screenOpen = true
        if (canUsePickup) pickup.open()
        onPauseOrDispose {
            screenOpen = false
            pickup.close()
        }
    }

    var editingPin by remember { mutableStateOf(false) }
    var selectedPin by remember { mutableStateOf<PickupPoint?>(null) }
    var focus by remember { mutableStateOf<PickupPoint?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var mapsError by remember { mutableStateOf(false) }
    var request by remember { mutableStateOf<LocationUse?>(null) }
    var ready by remember { mutableStateOf<LocationUse?>(null) }
    var denied by remember { mutableStateOf<LocationUse?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val use = request
        request = null
        if (pickup.hasLocationPermission()) ready = use else denied = use
    }

    fun requestLocation(use: LocationUse) {
        denied = null
        pinError = null
        if (pickup.hasLocationPermission()) {
            ready = use
        } else {
            request = use
            permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    LaunchedEffect(screenOpen, canUsePickup, canEditPin, editingPin, state.canShare, ready) {
        if (!screenOpen) return@LaunchedEffect
        when (ready) {
            LocationUse.PICKUP_PIN -> {
                if (canEditPin && editingPin) {
                    val point = pickup.currentPickupPoint()
                    if (point != null) {
                        selectedPin = point
                        focus = point
                    } else {
                        pinError = "Couldn't find your current location. Try again."
                    }
                }
                ready = null
            }
            LocationUse.SHARE -> {
                if (canUsePickup && state.canShare) {
                    ready = null
                    pickup.startSharing()
                } else if (!beforeStart) {
                    ready = null
                }
            }
            null -> Unit
        }
    }

    val hasMapKey = BuildConfig.MAPS_API_KEY.isNotBlank()
    val placingPin = editingPin && canEditPin && hasMapKey
    val scrollState = rememberScrollState()
    var expanded by remember(rideId, showsTrip) { mutableStateOf(false) }
    BackHandler(enabled = expanded) { expanded = false }
    val people = if (canUsePickup) state.people else emptyList()
    val origin = campusPickupAddress(ride?.originFaculty.orEmpty())
    val destination = tripDestinationAddress(ride?.destinationZone.orEmpty())
    val mapDirections = ActiveRide(pickup = pin?.mapPoint()?.coordinates ?: origin, destination = destination)
    var retryRoute by remember { mutableStateOf(0) }
    val preview by rememberTripRoute(context, showsTrip && hasMapKey, origin, destination, pin, retryRoute)
    val draft = selectedPin.takeIf { editingPin && canEditPin }

    fun openMap(link: String) {
        mapsError = false
        try {
            uriHandler.openUri(link)
        } catch (_: IllegalArgumentException) {
            mapsError = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (placingPin) {
            Text(
                "Tap the map to place the pickup pin.",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) mapContent@{
            val mapOnly = expanded || placingPin
            if (hasMapKey) {
                TripMap(
                    originName = ride?.originFaculty.orEmpty(),
                    destinationName = ride?.destinationZone.orEmpty(),
                    pin = pin,
                    draft = draft,
                    focus = focus.takeIf { placingPin },
                    preview = preview,
                    people = people,
                    userId = pickup.userId,
                    modifier = if (mapOnly) Modifier.weight(1f) else Modifier.fillMaxHeight(0.50f),
                    expanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    onPinSelected = if (placingPin) { point ->
                        selectedPin = point
                        pinError = null
                    } else null
                )
            }
            if (mapOnly) {
                if (state.sharing) {
                    OutlinedButton(onClick = pickup::stopSharing) { Text("Stop sharing") }
                }
                return@mapContent
            }

            Column(
                modifier = Modifier.weight(1f).verticalScroll(scrollState)
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (showsTrip) "Driving route" else "Pickup point",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge
                    )
                    ride?.let { RideStatusBadge(it) }
                }
                ride?.let {
                    RideRoute(
                        it.originFaculty,
                        it.destinationZone,
                        destinationTint = if (showsTrip) DestinationCoral else MaterialTheme.colorScheme.primary
                    )
                }
                if (!hasMapKey) {
                    Text("In-app map unavailable.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showsTrip) {
                    val route = preview.route
                    when {
                        preview.loading -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("Loading driving route…")
                        }
                        route != null -> Text(
                            "${route.distanceKm.toPlainString()} km driving distance",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        hasMapKey -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Driving route unavailable.", Modifier.weight(1f))
                            TextButton(onClick = { retryRoute++ }) { Text("Retry") }
                        }
                    }
                    PrimaryButton(
                        onClick = { openMap(RideMessages.routeLink(mapDirections)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open route in Google Maps")
                    }
                } else {
                    if (pin == null && !editingPin) {
                        Text(if (canEditPin) "Choose the place where passengers should meet you."
                            else "Waiting for the driver to set the pickup point.")
                    }
                    if (pin != null && !editingPin) {
                        OutlinedButton(
                            onClick = { openMap(RideMessages.locationLink(pin.mapPoint())) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open pickup in Google Maps")
                        }
                    }
                    if (canEditPin && !editingPin) {
                        PrimaryButton(
                            onClick = { editingPin = true },
                            enabled = !state.working,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (pin == null) "Set pickup point" else "Move pickup pin")
                        }
                    }
                    if (editingPin && draft != null && !hasMapKey) Text("Current location selected.")
                }
                if (mapsError) Text("Couldn't open Google Maps.", color = MaterialTheme.colorScheme.error)

                if (!showsTrip) {
                    SectionCard(title = "Live locations") {
                        when {
                            ride == null -> Text("Ride status is unavailable.")
                            !beforeStart -> Text("Location sharing has ended for this ride.")
                            !isParticipant -> Text("Location is available to the driver and booked passengers.")
                            else -> {
                                state.statusMessage?.let { Text(it) }
                                if (state.canShare) {
                                    Text("Share only while this trip card is open.")
                                    if (state.sharing) {
                                        OutlinedButton(onClick = pickup::stopSharing) { Text("Stop sharing") }
                                    } else {
                                        PrimaryButton(enabled = !state.working, onClick = { requestLocation(LocationUse.SHARE) }) {
                                            Text("Share my location")
                                        }
                                    }
                                }
                                if (denied == LocationUse.SHARE) {
                                    Text("Your location is unavailable. Allow location access to share it.")
                                }
                                people.forEach { person ->
                                    val own = person.id == pickup.userId
                                    val name = if (own) "You" else person.name
                                    val message = when {
                                        person.id == state.checkingInPassengerId -> "Saving check-in…"
                                        person.checkedIn -> "Checked in"
                                        person.point != null && person.updatedAt != null -> "Updated ${pickupTimeText(person.updatedAt)}"
                                        else -> "Location unavailable"
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        val dot = when {
                                            person.point == null -> MaterialTheme.colorScheme.outline
                                            own -> OwnLocationBlue
                                            else -> SharedLocationGreen
                                        }
                                        Box(Modifier.size(10.dp).background(dot, CircleShape))
                                        Column {
                                            Text(name, style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                message,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (trip.isMyRide && !own && !person.checkedIn && person.id != state.checkingInPassengerId) {
                                        OutlinedButton(
                                            onClick = { pickup.checkIn(person.id) },
                                            enabled = !state.working && !savingCheckIn
                                        ) {
                                            Text("Check in ${person.name}")
                                        }
                                    }
                                }
                                if (people.isEmpty() && state.statusMessage == null) Text("No live locations available.")
                            }
                        }
                        state.actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
                if (beforeStart && visibleVehicle != null) {
                    SectionCard(title = "Driver vehicle") { RideVehicleFields(visibleVehicle) }
                }
                if (ride != null && showsTrip && isParticipant) {
                    OutlinedButton(onClick = { onOpenRideTools(ride) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cost split & safety")
                    }
                    RideTripDetails(ride, showDriver = true, useBookedShare = true, rideVehicle = visibleVehicle)
                }
            }
        }
        if (canEditPin && editingPin) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                if (denied == LocationUse.PICKUP_PIN) Text("Allow location access to use your current location.")
                pinError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(
                    onClick = { requestLocation(LocationUse.PICKUP_PIN) },
                    enabled = ready != LocationUse.PICKUP_PIN && !state.working
                ) {
                    Text(if (ready == LocationUse.PICKUP_PIN) "Finding your location…" else "Use my current location")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrimaryButton(
                        modifier = Modifier.weight(1f),
                        enabled = draft != null && !state.working && ready != LocationUse.PICKUP_PIN,
                        onClick = {
                            draft?.let { point ->
                                pickup.savePin(point) {
                                    editingPin = false
                                    selectedPin = null
                                    focus = null
                                }
                            }
                        }
                    ) { Text("Save pickup point") }
                    TextButton(
                        enabled = !state.working,
                        onClick = {
                            editingPin = false
                            selectedPin = null
                            focus = null
                            ready = null
                            pinError = null
                        }
                    ) { Text("Cancel") }
                }
            }
        } else {
            trip.driverAction?.let { action ->
                PrimaryButton(
                    enabled = action != RideLifecycleAction.START || !savingCheckIn,
                    onClick = {
                        if (action != RideLifecycleAction.START || pickup.uiState.value.checkingInPassengerId == null) {
                            booking.onLifecycleActionClicked(action)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
                ) { Text(action.label) }
            }
        }
    }

    if (ride != null) {
        trip.lifecycleDialog?.let { dialog ->
            val estimate = preview.route?.distanceKm?.toDouble()
            val completionRide = if (estimate != null && estimate > 0.0) {
                ride.copy(estimatedDistanceKm = estimate)
            } else ride
            RideLifecycleDialog(
                completionRide,
                dialog,
                trip.canPerform(dialog.action) && (dialog.action != RideLifecycleAction.START || !savingCheckIn),
                { distance ->
                    if (dialog.action != RideLifecycleAction.START || pickup.uiState.value.checkingInPassengerId == null) {
                        booking.onConfirmLifecycleAction(distance)
                    }
                },
                booking::onDismissLifecycleDialog,
                trip.startBlockedReason
            )
        }
    }
}
