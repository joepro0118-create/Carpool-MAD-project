package com.um.carpool.feature.rides.booking.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.EventSeat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.core.presentation.EmptyStateView
import com.um.carpool.core.presentation.ErrorStateView
import com.um.carpool.core.presentation.LoadingStateView
import com.um.carpool.feature.rides.feed.ui.RideRoute
import com.um.carpool.feature.rides.feed.ui.formatDeparture
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun MyRidesRoute(
    userId: String,
    isDriver: Boolean,
    onRideClick: (Ride) -> Unit
) {
    val ridesKey = "my-rides-$userId-$isDriver"
    val viewModel: MyRidesViewModel = koinViewModel(key = ridesKey) { parametersOf(userId, isDriver) }
    key(ridesKey) {
        val rides by viewModel.rides.collectAsStateWithLifecycle()
        MyRidesList(rides, isDriver, viewModel::retry, onRideClick)
    }
}

@Composable
private fun MyRidesList(
    state: Resource<List<Ride>>,
    isDriver: Boolean,
    onRetry: () -> Unit,
    onRideClick: (Ride) -> Unit
) {
    when (state) {
        Resource.Loading -> LoadingStateView(message = "Loading your rides…")
        is Resource.Error -> ErrorStateView(
            title = "Could not load your rides",
            message = state.message,
            onRetry = onRetry
        )
        is Resource.Success -> if (state.data.isEmpty()) {
            EmptyStateView(
                title = if (isDriver) "No rides offered" else "No booked rides",
                message = if (isDriver) "Rides you offer will appear here." else "Rides you book will appear here.",
                icon = if (isDriver) Icons.Outlined.DirectionsCar else Icons.Outlined.EventSeat
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.data, key = { it.id }) { ride ->
                    MyRideCard(ride = ride, onClick = { onRideClick(ride) })
                }
            }
        }
    }
}

@Composable
private fun MyRideCard(ride: Ride, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow, contentColor = colors.onSurface),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RideStatusBadge(ride)
            RideRoute(ride.originFaculty, ride.destinationZone)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(formatDeparture(ride.departureEpochMillis), style = MaterialTheme.typography.bodyMedium)
                    if (ride.status != RideStatus.CANCELLED) {
                        Text(
                            "${ride.availableSeats} of ${ride.totalSeats} seats available",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = colors.primary)
            }
        }
    }
}

@Composable
internal fun RideStatusBadge(ride: Ride) {
    val colors = MaterialTheme.colorScheme
    val cancelled = ride.status == RideStatus.CANCELLED
    val status = when {
        cancelled -> "Cancelled"
        ride.status == RideStatus.COMPLETED -> "Completed"
        ride.status == RideStatus.IN_PROGRESS -> "In progress"
        ride.status == RideStatus.FULL || ride.availableSeats == 0 -> "Full"
        ride.departureEpochMillis < System.currentTimeMillis() -> "Departure passed"
        else -> "Upcoming"
    }
    Surface(
        shape = CircleShape,
        color = if (cancelled) colors.errorContainer else colors.primaryContainer,
        contentColor = if (cancelled) colors.onErrorContainer else colors.onPrimaryContainer
    ) {
        Text(
            text = status,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium
        )
    }
}
