package com.um.carpool.feature.rides.booking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.um.carpool.core.model.Ride
import com.um.carpool.core.ui.PrimaryButton
import com.um.carpool.feature.rides.feed.ui.formatDeparture
import com.um.carpool.feature.rides.feed.ui.formatRinggit

/**
 * Confirm, progress and result steps for reserving a seat.
 * While the transaction runs the dialog cannot be dismissed, so the rider
 * always learns whether they got the seat.
 */
@Composable
fun PassengerBookingDialog(
    ride: Ride,
    state: BookingDialogState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (state == BookingDialogState.Hidden) return
    val processing = state == BookingDialogState.Processing

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = !processing, dismissOnClickOutside = !processing),
        modifier = Modifier.testTag("booking_dialog"),
        icon = {
            when (state) {
                BookingDialogState.Success ->
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)

                is BookingDialogState.Failed ->
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)

                else -> Icon(Icons.Default.EventSeat, contentDescription = null)
            }
        },
        title = {
            Text(
                when (state) {
                    BookingDialogState.Success -> "Seat booked"
                    is BookingDialogState.Failed -> if (state.rideFull) "Ride full" else "Booking failed"
                    BookingDialogState.Processing -> "Reserving your seat"
                    else -> "Book a seat?"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    BookingDialogState.Success -> Text(
                        "You're on ${ride.driverName.ifBlank { "the driver" }}'s ride from " +
                            "${ride.originFaculty} to ${ride.destinationZone}. " +
                            "Be at the pickup point before ${formatDeparture(ride.departureEpochMillis)}."
                    )

                    is BookingDialogState.Failed -> Text(state.message)

                    else -> {
                        RideSummary(ride)
                        if (processing) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                "Checking seats and confirming with the server...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                BookingDialogState.Confirming, BookingDialogState.Processing -> PrimaryButton(
                    onClick = onConfirm,
                    enabled = !processing,
                    modifier = Modifier.testTag("booking_confirm")
                ) { Text(if (processing) "Booking..." else "Confirm booking") }

                else -> TextButton(onClick = onDismiss) { Text("Done") }
            }
        },
        dismissButton = {
            if (state == BookingDialogState.Confirming) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun RideSummary(ride: Ride) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SummaryRow("Route", "${ride.originFaculty} to ${ride.destinationZone}")
        SummaryRow("Departs", formatDeparture(ride.departureEpochMillis))
        SummaryRow("Seats left", "${ride.availableSeats} of ${ride.totalSeats}")
        if (ride.baseFuelCostRm > 0.0) {
            SummaryRow("Est. share", formatRinggit(ride.estimatedSplitCostRm))
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .weight(0.6f)
                .padding(start = 8.dp)
        )
    }
}

private val previewRide = Ride(
    id = "p1",
    driverName = "Aisyah Rahman",
    driverVerified = true,
    originFaculty = "FSKTM",
    destinationZone = "Section 17",
    departureEpochMillis = 1_798_000_000_000L,
    availableSeats = 2,
    totalSeats = 4,
    baseFuelCostRm = 12.0
)

@Preview
@Composable
private fun BookingDialogConfirmPreview() {
    MaterialTheme {
        PassengerBookingDialog(previewRide, BookingDialogState.Confirming, onConfirm = {}, onDismiss = {})
    }
}

@Preview
@Composable
private fun BookingDialogProcessingPreview() {
    MaterialTheme {
        PassengerBookingDialog(previewRide, BookingDialogState.Processing, onConfirm = {}, onDismiss = {})
    }
}

@Preview
@Composable
private fun BookingDialogFullPreview() {
    MaterialTheme {
        PassengerBookingDialog(
            previewRide,
            BookingDialogState.Failed("Ride Full. Someone booked the last seat just before you.", rideFull = true),
            onConfirm = {},
            onDismiss = {}
        )
    }
}
