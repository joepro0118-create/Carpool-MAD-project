package com.um.carpool.feature.cost_safety.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.um.carpool.BuildConfig
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideVehicle
import com.um.carpool.core.ui.RideTopBar
import com.um.carpool.core.ui.SectionCard
import com.um.carpool.feature.cost_safety.data.CurrentPosition
import com.um.carpool.feature.cost_safety.data.EmergencySOSManager
import com.um.carpool.feature.cost_safety.data.GoogleRideRoutes
import com.um.carpool.feature.cost_safety.domain.ActiveRide
import com.um.carpool.feature.cost_safety.domain.CostCalculator
import com.um.carpool.feature.cost_safety.domain.MapPoint
import com.um.carpool.feature.cost_safety.domain.RideMessages
import com.um.carpool.feature.cost_safety.domain.RideRoute
import com.um.carpool.feature.rides.feed.ui.formatRinggit
import com.um.carpool.feature.rides.pickup.campusPickupAddress
import com.um.carpool.feature.rides.pickup.tripDestinationAddress
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class LocationAction { SOS, SHARE }

@Composable
fun ActiveRideScreen(
    initialRide: ActiveRide,
    bookedRide: Ride? = null,
    driverVehicle: RideVehicle? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val routes = remember(context) { GoogleRideRoutes(context) }
    val safety = remember(context) { EmergencySOSManager(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val capacity = initialRide.passengerCapacity.coerceIn(0, 6)
    var pickup by rememberSaveable { mutableStateOf(initialRide.pickup) }
    var destination by rememberSaveable { mutableStateOf(initialRide.destination) }
    var driver by rememberSaveable { mutableStateOf(initialRide.driverName) }
    var plate by rememberSaveable { mutableStateOf(initialRide.vehiclePlate) }
    var passengers by rememberSaveable { mutableStateOf(initialRide.passengerCount.coerceIn(0, capacity)) }
    var tolls by rememberSaveable { mutableStateOf(initialRide.tollsRm.toPlainString()) }
    var distance by rememberSaveable { mutableStateOf("") }
    val pickupPin = if (bookedRide != null) {
        bookedRide.pickupLocation?.let { MapPoint(it.latitude, it.longitude) }
    } else initialRide.pickupPin
    var loadedRoute by remember(pickupPin) { mutableStateOf<RideRoute?>(null) }
    var routeLoading by remember { mutableStateOf(false) }
    var routeError by remember(pickupPin) { mutableStateOf<String?>(null) }
    var showSos by rememberSaveable { mutableStateOf(false) }
    var showShare by rememberSaveable { mutableStateOf(false) }
    var position by remember { mutableStateOf<CurrentPosition?>(null) }
    var pendingLocation by remember { mutableStateOf<LocationAction?>(null) }

    val ride = initialRide.copy(
        pickup = bookedRide?.originFaculty?.let(::campusPickupAddress) ?: pickup.trim(),
        destination = bookedRide?.destinationZone?.let(::tripDestinationAddress) ?: destination.trim(),
        driverName = bookedRide?.driverName ?: driver.trim(),
        vehiclePlate = if (bookedRide != null) driverVehicle?.licensePlate.orEmpty() else plate.trim(),
        vehicleModel = if (bookedRide != null) driverVehicle?.model.orEmpty() else initialRide.vehicleModel,
        pickupPin = pickupPin
    )
    val latestRide by rememberUpdatedState(ride)
    val canRoute = ride.destination.isNotBlank() &&
        (pickupPin != null || (ride.pickup.isNotBlank() && !ride.pickup.equals(ride.destination, ignoreCase = true)))

    fun report(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun changeRoute() {
        if (loadedRoute != null) distance = ""
        loadedRoute = null
        routeError = null
    }

    fun locate(action: LocationAction) {
        pendingLocation = action
        scope.launch {
            val current = safety.currentPosition()
            pendingLocation = null
            if (action == LocationAction.SOS) {
                if (showSos) position = current
                if (showSos && current == null) report("Current location is unavailable.")
            } else {
                if (current == null) report("Current location is unavailable. Sharing the planned route.")
                if (!safety.share(RideMessages.share(latestRide, current?.point))) {
                    report("No sharing app is available.")
                }
            }
        }
    }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val action = pendingLocation
        if (action != null) {
            if (grants.values.any { it } || safety.canLocate()) {
                locate(action)
            } else {
                pendingLocation = null
                if (action == LocationAction.SHARE) {
                    if (!safety.share(RideMessages.share(ride, null))) report("No sharing app is available.")
                } else {
                    report("Location permission is off. The call and text options are available.")
                }
            }
        }
    }

    fun requestLocation(action: LocationAction) {
        if (pendingLocation != null) return
        if (safety.canLocate()) {
            locate(action)
        } else {
            pendingLocation = action
            locationPermission.launch(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION
            ))
        }
    }

    BackHandler { onBack() }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            RideTopBar(
                title = "Ride tools",
                onBack = onBack,
                actions = {
                    TextButton(onClick = {
                        position = null
                        showSos = true
                        if (safety.canLocate() && pendingLocation == null) locate(LocationAction.SOS)
                    }) { Text("SOS", color = MaterialTheme.colorScheme.error) }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionCard(title = "Route") {
                RideField("Pickup point", bookedRide?.originFaculty ?: pickup, {
                    pickup = it
                    changeRoute()
                }, enabled = !routeLoading, readOnly = bookedRide != null)
                RideField("Destination", bookedRide?.destinationZone ?: destination, {
                    destination = it
                    changeRoute()
                }, enabled = !routeLoading, readOnly = bookedRide != null)
                if (pickupPin != null) {
                    OutlinedButton(onClick = {
                        if (!safety.openDirections(RideMessages.locationLink(pickupPin))) {
                            report("No maps app or browser is available.")
                        }
                    }) { Text("View saved pickup pin") }
                }
                if (routes.isConfigured) {
                    Button(
                        enabled = canRoute && !routeLoading,
                        onClick = {
                            routeLoading = true
                            routeError = null
                            scope.launch {
                                try {
                                    val result = routes.load(ride.pickup, ride.destination, pickupPin)
                                    loadedRoute = result
                                    distance = result.distanceKm.toPlainString()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    routeError = "Driving route unavailable. Check the addresses or enter the road distance."
                                } finally {
                                    routeLoading = false
                                }
                            }
                        }
                    ) { Text("Load driving route") }
                }
                if (routeLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                routeError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val route = loadedRoute
                if (route != null && BuildConfig.MAPS_API_KEY.isNotBlank()) {
                    ActiveRideMapScreen(route, ride.pickup, ride.destination, pickupPin)
                }
                if (route != null) {
                    Text("Google route distance ${route.distanceKm.toPlainString()} km")
                }
                if (canRoute) {
                    OutlinedButton(onClick = {
                        if (!safety.openDirections(RideMessages.routeLink(ride))) report("No maps app or browser is available.")
                    }) { Text("Open in Google Maps") }
                }
            }

            if (bookedRide != null) {
                SectionCard(title = "Shared fare") {
                    val estimate = bookedRide.currentShareRm
                    if (estimate != null) {
                        Text("Estimated share ${formatRinggit(estimate)} per person")
                        Text("Trip total ${formatRinggit(bookedRide.baseFuelCostRm)}")
                        Text("Includes ${formatRinggit(bookedRide.tollsRm)} in estimated tolls.")
                    } else {
                        Text("Fare estimate unavailable")
                    }
                }
            } else {
                SectionCard(title = "Fuel and toll split") {
                    RideField("Road distance (km)", distance, { distance = it }, decimal = true)
                    RideField("Tolls (RM)", tolls, { tolls = it }, decimal = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { passengers-- }, enabled = passengers > 0) { Text("− Passenger") }
                        OutlinedButton(onClick = { passengers++ }, enabled = passengers < capacity) { Text("+ Passenger") }
                    }
                    Text("1 driver + $passengers ${if (passengers == 1) "passenger" else "passengers"}")
                    val km = CostCalculator.parseAmount(distance)
                    val toll = if (tolls.isBlank()) BigDecimal.ZERO else CostCalculator.parseAmount(tolls)
                    if (km != null && toll != null) {
                        val cost = CostCalculator.calculate(km, toll, passengers)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Estimated share RM ${cost.perPersonRm.toPlainString()}",
                                    style = MaterialTheme.typography.titleMedium)
                                Text("Fuel RM ${cost.fuelRm.toPlainString()} · Tolls RM ${cost.tollsRm.toPlainString()}")
                                Text("Trip total RM ${cost.totalRm.toPlainString()}")
                            }
                        }
                    } else if (distance.isNotBlank() || toll == null) {
                        Text("Enter a valid distance and toll amount to see the split.")
                    }
                }
            }

            SectionCard(title = "Share trip") {
                if (bookedRide != null) {
                    Text(ride.driverName.ifBlank { "UM driver" })
                    if (ride.vehicleModel.isNotBlank()) Text("Car model ${ride.vehicleModel}")
                    if (ride.vehiclePlate.isNotBlank()) Text("Vehicle plate ${ride.vehiclePlate}")
                    if (driverVehicle == null) Text("Vehicle details unavailable")
                } else {
                    RideField("Driver name (optional)", driver, { driver = it })
                    RideField("Vehicle plate (optional)", plate, { plate = it })
                }
                OutlinedButton(enabled = canRoute && pendingLocation == null, onClick = { showShare = true }) {
                    Text("Share trip details")
                }
                if (pendingLocation == LocationAction.SHARE) {
                    Text("Getting your current location…")
                }
            }
        }
    }

    if (showShare) {
        AlertDialog(
            onDismissRequest = { showShare = false },
            title = { Text("Share your trip") },
            text = { Text("Choose whether to include your current location.") },
            confirmButton = {
                TextButton(onClick = {
                    showShare = false
                    requestLocation(LocationAction.SHARE)
                }) { Text("Include location") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showShare = false
                    if (!safety.share(RideMessages.share(ride, null))) report("No sharing app is available.")
                }) { Text("Share route only") }
            }
        )
    }
    if (showSos) {
        val coordinates = position?.point
        AlertDialog(
            onDismissRequest = { showSos = false },
            title = { Text("UM Security SOS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(RideMessages.securityNumberDisplay, style = MaterialTheme.typography.titleMedium)
                    when {
                        coordinates != null -> {
                            Text("Current location")
                            Text(coordinates.coordinates)
                            position?.accuracyMeters?.let { Text("Accuracy about $it m") }
                        }
                        pendingLocation == LocationAction.SOS -> Text("Getting your current location…")
                        else -> Text("You can call now or add your current coordinates.")
                    }
                    pickupPin?.let { Text("Saved pickup pin ${it.coordinates}") }
                    TextButton(
                        enabled = pendingLocation == null,
                        onClick = { requestLocation(LocationAction.SOS) }
                    ) { Text(if (coordinates == null) "Add current location" else "Refresh location") }
                    TextButton(onClick = {
                        if (!safety.draftSms(RideMessages.emergency(ride, coordinates))) {
                            report("No SMS app is available.")
                        }
                    }) { Text("Draft SOS text") }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (!safety.openDialer()) report("No dialer is available. Call ${RideMessages.securityNumberDisplay}.")
                }) { Text("Call UM Security") }
            },
            dismissButton = { TextButton(onClick = { showSos = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun RideField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean = true,
    decimal: Boolean = false,
    readOnly: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        readOnly = readOnly,
        keyboardOptions = if (decimal) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
internal fun ActiveRideMapScreen(route: RideRoute, pickup: String, destination: String, pickupPin: MapPoint? = null) {
    val points = remember(route) { route.points.map { LatLng(it.latitude, it.longitude) } }
    val camera = rememberCameraPositionState()
    val routeColor = MaterialTheme.colorScheme.primary
    val pickupPosition = pickupPin?.let { LatLng(it.latitude, it.longitude) } ?: points.first()
    val pickupMarker = remember(pickupPosition) { MarkerState(position = pickupPosition) }
    val destinationMarker = remember(points.last()) { MarkerState(position = points.last()) }
    var mapLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(mapLoaded, points, pickupPosition) {
        if (mapLoaded) {
            val bounds = LatLngBounds.builder().include(pickupPosition).apply { points.forEach { include(it) } }.build()
            camera.move(CameraUpdateFactory.newLatLngBounds(bounds, 60))
        }
    }
    GoogleMap(
        modifier = Modifier.fillMaxWidth().height(230.dp),
        cameraPositionState = camera,
        onMapLoaded = { mapLoaded = true }
    ) {
        Marker(state = pickupMarker, title = pickup)
        Marker(state = destinationMarker, title = destination)
        Polyline(points = points, color = routeColor, width = 10f)
    }
}
