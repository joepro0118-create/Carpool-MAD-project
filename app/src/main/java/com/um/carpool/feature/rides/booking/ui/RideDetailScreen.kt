package com.um.carpool.feature.rides.booking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.core.model.RideVehicle
import com.um.carpool.core.presentation.ErrorStateView
import com.um.carpool.core.presentation.LoadingStateView
import com.um.carpool.core.ui.IconBadge
import com.um.carpool.core.ui.MemberAvatar
import com.um.carpool.core.ui.PrimaryButton
import com.um.carpool.core.ui.SectionCard
import com.um.carpool.core.ui.UmRideTheme
import com.um.carpool.feature.rides.booking.domain.RideLifecycleAction
import com.um.carpool.feature.rides.feed.ui.RideRoute
import com.um.carpool.feature.rides.feed.ui.formatDeparture
import com.um.carpool.feature.rides.feed.ui.formatRinggit
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** Entry point used by the NavHost for `rides/detail/{rideId}`. */
@Composable
fun RideDetailRoute(
    rideId: String,
    modifier: Modifier = Modifier,
    onOpenRideTools: ((Ride) -> Unit)? = null,
    onOpenPickup: ((Ride) -> Unit)? = null,
    onTripCompleted: () -> Unit = {},
    viewModel: BookingViewModel = koinViewModel(key = rideId) { parametersOf(rideId) }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val vehicle by viewModel.rideVehicle.collectAsStateWithLifecycle()
    val ride = state.ride.dataOrNull()
    val isParticipant = state.isMyRide || state.isBookedByMe
    var watchingRide by remember(rideId) { mutableStateOf(false) }
    var sawPickup by remember(rideId) { mutableStateOf(false) }
    var sawOngoingTrip by remember(rideId) { mutableStateOf(false) }
    LifecycleResumeEffect(rideId) {
        watchingRide = true
        onPauseOrDispose {
            watchingRide = false
            sawPickup = false
        }
    }
    LaunchedEffect(watchingRide, ride?.status, isParticipant) {
        if (!watchingRide) return@LaunchedEffect
        when {
            ride?.status?.isBeforeStart == true -> sawPickup = true
            ride?.status == RideStatus.IN_PROGRESS -> {
                sawOngoingTrip = true
                if (sawPickup && isParticipant) {
                    sawPickup = false
                    onOpenPickup?.invoke(ride)
                }
            }
            //ride?.status == RideStatus.COMPLETED && sawOngoingTrip && isParticipant -> onTripCompleted()
        }
    }
    RideDetailScreen(
        state = state,
        onBookSeat = viewModel::onBookSeatClicked,
        onConfirmBooking = viewModel::onConfirmBooking,
        onDismissDialog = viewModel::onDismissDialog,
        onRetry = viewModel::retry,
        onLifecycleAction = viewModel::onLifecycleActionClicked,
        onConfirmLifecycle = viewModel::onConfirmLifecycleAction,
        onDismissLifecycle = viewModel::onDismissLifecycleDialog,
        onOpenRideTools = onOpenRideTools,
        onOpenPickup = onOpenPickup,
        rideVehicle = vehicle.takeIf { state.canSeeVehicle },
        modifier = modifier
    )
}

@Composable
fun RideDetailScreen(
    state: RideDetailUiState,
    onBookSeat: () -> Unit,
    onConfirmBooking: () -> Unit,
    onDismissDialog: () -> Unit,
    onRetry: () -> Unit,
    onLifecycleAction: (RideLifecycleAction) -> Unit,
    onConfirmLifecycle: (Double?) -> Unit,
    onDismissLifecycle: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenRideTools: ((Ride) -> Unit)? = null,
    onOpenPickup: ((Ride) -> Unit)? = null,
    rideVehicle: RideVehicle? = null
) {
    when (val rideState = state.ride) {
        Resource.Loading -> LoadingStateView(modifier = modifier, message = "Loading ride...")

        is Resource.Error -> ErrorStateView(
            title = "Could not open this ride",
            message = rideState.message,
            onRetry = onRetry,
            modifier = modifier
        )

        is Resource.Success -> {
            val ride = rideState.data
            val bookingAction = bookingActionFor(ride, state)
            val driverAction = state.driverAction
            val cancellationAction = state.cancellationAction
            val cancelled = ride.status == RideStatus.CANCELLED
            val completed = ride.status == RideStatus.COMPLETED
            val paymentUserId = state.currentUserId?.takeIf {
                completed && ride.finalShareRm != null && (state.isMyRide || state.isBookedByMe)
            }
            RideDetailContent(
                ride = ride,
                onOpenRideTools = onOpenRideTools.takeUnless { cancelled || completed },
                onOpenPickup = onOpenPickup.takeIf { !completed && (state.isMyRide || state.isBookedByMe) },
                isParticipant = state.isMyRide || state.isBookedByMe,
                showTripShare = !completed || ride.finalShareRm == null || state.isMyRide,
                rideVehicle = rideVehicle.takeIf { state.canSeeVehicle },
                paymentContent = {
                    paymentUserId?.let { RidePaymentCard(ride, it) }
                },
                modifier = modifier
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (cancelled) {
                        Text(
                            text = if (state.isMyRide) "You cancelled this ride." else bookingAction.label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!completed) {
                        PrimaryButton(
                            onClick = { if (driverAction == null) onBookSeat() else onLifecycleAction(driverAction) },
                            enabled = driverAction != null || bookingAction == BookingAction.Book,
                            modifier = Modifier.fillMaxWidth()
                                .testTag(if (driverAction == null) "book_seat_button" else "driver_ride_action")
                        ) {
                            Text(driverAction?.label ?: bookingAction.label)
                        }
                    }
                    if (cancellationAction != null) {
                        OutlinedButton(
                            onClick = { onLifecycleAction(cancellationAction) },
                            modifier = Modifier.fillMaxWidth().testTag("cancel_ride_or_booking"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text(cancellationAction.label)
                        }
                    }
                }
            }
            PassengerBookingDialog(
                ride = ride,
                state = state.dialog,
                onConfirm = onConfirmBooking,
                onDismiss = onDismissDialog
            )
            state.lifecycleDialog?.let { dialog ->
                RideLifecycleDialog(
                    ride,
                    dialog,
                    state.canPerform(dialog.action),
                    onConfirmLifecycle,
                    onDismissLifecycle,
                    state.startBlockedReason
                )
            }
        }
    }
}

/** What the bottom button shows; only [BookingAction.Book] is tappable. */
enum class BookingAction(val label: String) {
    Book("Book a seat"),
    AlreadyBooked("You're booked on this ride"),
    OwnRide("This is your ride"),
    Full("Ride full"),
    Cancelled("The driver cancelled this ride."),
    Closed("Ride no longer open")
}

fun bookingActionFor(ride: Ride, state: RideDetailUiState): BookingAction = when {
    ride.status == RideStatus.CANCELLED -> BookingAction.Cancelled
    state.isMyRide -> BookingAction.OwnRide
    state.isBookedByMe -> BookingAction.AlreadyBooked
    ride.status == RideStatus.FULL -> BookingAction.Full
    ride.status != RideStatus.OPEN -> BookingAction.Closed
    ride.availableSeats <= 0 -> BookingAction.Full
    else -> BookingAction.Book
}

@Composable
private fun RideDetailContent(
    ride: Ride,
    onOpenRideTools: ((Ride) -> Unit)? = null,
    onOpenPickup: ((Ride) -> Unit)? = null,
    isParticipant: Boolean,
    showTripShare: Boolean,
    rideVehicle: RideVehicle?,
    modifier: Modifier = Modifier,
    paymentContent: @Composable () -> Unit,
    rideAction: @Composable () -> Unit
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Route", style = MaterialTheme.typography.titleMedium)
                    RideStatusBadge(ride)
                }
                RideRoute(ride.originFaculty, ride.destinationZone)
                RideDriver(ride)
                rideVehicle?.let { RideVehicleFields(it) }
            }

            if (onOpenPickup != null) {
                OutlinedButton(onClick = { onOpenPickup(ride) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(if (ride.status == RideStatus.IN_PROGRESS) "Trip map" else "Pickup map")
                }
            }

            RideTripDetails(ride, useBookedShare = isParticipant, showShare = showTripShare)
            paymentContent()

            if (onOpenRideTools != null) {
                OutlinedButton(
                    onClick = { onOpenRideTools(ride) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_ride_tools_button")
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Map, Cost Split & Safety (SOS)")
                }
            }
        }

        rideAction()
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
internal fun RideTripDetails(
    ride: Ride,
    showDriver: Boolean = false,
    useBookedShare: Boolean = false,
    rideVehicle: RideVehicle? = null,
    showShare: Boolean = true
) {
    val started = ride.status == RideStatus.IN_PROGRESS || ride.status == RideStatus.COMPLETED
    val share = if (useBookedShare) ride.currentShareRm else ride.finalShareRm
        ?: ride.estimatedSplitCostRm.takeIf { ride.hasFareEstimate }
    SectionCard(title = "Trip details") {
        if (showDriver) RideDriver(ride)
        rideVehicle?.let { RideVehicleFields(it) }
        DetailRow(
            Icons.Default.Schedule,
            if (started) "Scheduled departure" else "Departs",
            formatDeparture(ride.departureEpochMillis)
        )
        if (ride.status != RideStatus.CANCELLED) {
            val seats = if (started) ride.bookedSeats else ride.availableSeats
            val checkedIn = ride.checkedInPassengerCount.takeIf { started }
            DetailRow(
                Icons.Default.EventSeat,
                when {
                    checkedIn != null -> "Checked-in passengers"
                    started -> "Booked seats"
                    else -> "Seats left"
                },
                checkedIn?.toString() ?: "$seats of ${ride.totalSeats}"
            )
            if (showShare) {
                DetailRow(
                    Icons.Default.Payments,
                    if (ride.finalShareRm != null) "Final share" else "Est. share",
                    share?.let(::formatRinggit) ?: "Fare estimate unavailable"
                )
            }
            if (!started && ride.genderPreference.isNotBlank()) {
                DetailRow(Icons.Default.People, "Who can join", ride.genderPreference)
            }
        }
    }
}

@Composable
internal fun RideVehicleFields(vehicle: RideVehicle) {
    if (vehicle.model.isNotBlank()) DetailRow(Icons.Outlined.DirectionsCar, "Car model", vehicle.model)
    if (vehicle.licensePlate.isNotBlank()) DetailRow(Icons.Outlined.Badge, "Vehicle plate", vehicle.licensePlate)
}

@Composable
private fun RideDriver(ride: Ride) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MemberAvatar(ride.driverName, Modifier.size(38.dp))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                "Driver",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = ride.driverName.ifBlank { "UM driver" },
                style = MaterialTheme.typography.titleMedium
            )
        }
        if (ride.driverVerified) {
            Icon(
                Icons.Default.Verified,
                contentDescription = "Verified UM member",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun DetailRow(icon: ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconBadge(icon, Modifier.size(36.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun RideDetailScreenPreview() {
    UmRideTheme {
        RideDetailScreen(
            state = RideDetailUiState(
                ride = Resource.Success(
                    Ride(
                        id = "p1",
                        driverId = "driver",
                        driverName = "Aisyah Rahman",
                        driverVerified = true,
                        originFaculty = "FSKTM",
                        destinationZone = "Section 17",
                        departureEpochMillis = 1_798_000_000_000L,
                        availableSeats = 2,
                        totalSeats = 4,
                        baseFuelCostRm = 12.0,
                        genderPreference = "No Preference"
                    )
                ),
                currentUserId = "rider"
            ),
            onBookSeat = {},
            onConfirmBooking = {},
            onDismissDialog = {},
            onRetry = {},
            onLifecycleAction = {},
            onConfirmLifecycle = {},
            onDismissLifecycle = {}
        )
    }
}
