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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.core.presentation.ErrorStateView
import com.um.carpool.core.presentation.LoadingStateView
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
    viewModel: BookingViewModel = koinViewModel(key = rideId) { parametersOf(rideId) }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RideDetailScreen(
        state = state,
        onBookSeat = viewModel::onBookSeatClicked,
        onConfirmBooking = viewModel::onConfirmBooking,
        onDismissDialog = viewModel::onDismissDialog,
        onRetry = viewModel::retry,
        onOpenRideTools = onOpenRideTools,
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
    modifier: Modifier = Modifier,
    onOpenRideTools: ((Ride) -> Unit)? = null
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
            RideDetailContent(
                ride = ride,
                action = bookingActionFor(ride, state),
                onBookSeat = onBookSeat,
                onOpenRideTools = onOpenRideTools,
                modifier = modifier
            )
            PassengerBookingDialog(
                ride = ride,
                state = state.dialog,
                onConfirm = onConfirmBooking,
                onDismiss = onDismissDialog
            )
        }
    }
}

/** What the bottom button shows; only [BookingAction.Book] is tappable. */
enum class BookingAction(val label: String) {
    Book("Book a seat"),
    AlreadyBooked("You're booked on this ride"),
    OwnRide("This is your ride"),
    Full("Ride full"),
    Closed("Ride no longer open")
}

fun bookingActionFor(ride: Ride, state: RideDetailUiState): BookingAction = when {
    state.isMyRide -> BookingAction.OwnRide
    state.isBookedByMe -> BookingAction.AlreadyBooked
    ride.status == RideStatus.FULL || ride.availableSeats <= 0 -> BookingAction.Full
    ride.status != RideStatus.OPEN -> BookingAction.Closed
    else -> BookingAction.Book
}

@Composable
private fun RideDetailContent(
    ride: Ride,
    action: BookingAction,
    onBookSeat: () -> Unit,
    onOpenRideTools: ((Ride) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = ride.driverName.ifBlank { "UM driver" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (ride.driverVerified) {
                            Icon(
                                Icons.Default.Verified,
                                contentDescription = "Verified UM member",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    HorizontalDivider()
                    DetailRow(Icons.Default.School, "Pickup", ride.originFaculty)
                    DetailRow(Icons.Default.Place, "Destination", ride.destinationZone)
                    DetailRow(Icons.Default.Schedule, "Departs", formatDeparture(ride.departureEpochMillis))
                    DetailRow(Icons.Default.EventSeat, "Seats left", "${ride.availableSeats} of ${ride.totalSeats}")
                    DetailRow(
                        Icons.Default.Payments,
                        "Est. share",
                        if (ride.baseFuelCostRm > 0.0) formatRinggit(ride.estimatedSplitCostRm) else "Calculated after booking"
                    )
                    if (ride.genderPreference.isNotBlank()) {
                        DetailRow(Icons.Default.People, "Who can join", ride.genderPreference)
                    }
                }
            }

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

        Button(
            onClick = onBookSeat,
            enabled = action == BookingAction.Book,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .height(52.dp)
                .testTag("book_seat_button")
        ) {
            Text(action.label)
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun DetailRow(icon: ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun RideDetailScreenPreview() {
    MaterialTheme {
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
            onRetry = {}
        )
    }
}
