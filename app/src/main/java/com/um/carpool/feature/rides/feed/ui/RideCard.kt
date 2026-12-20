package com.um.carpool.feature.rides.feed.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.um.carpool.core.model.Ride
import com.um.carpool.feature.rides.feed.domain.CAMPUS_ZONE
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val departureFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH).withZone(CAMPUS_ZONE)

fun formatDeparture(epochMillis: Long): String =
    departureFormatter.format(Instant.ofEpochMilli(epochMillis))

fun formatRinggit(amount: Double): String = String.format(Locale.ENGLISH, "RM %.2f", amount)

@Composable
fun RideCard(
    ride: Ride,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("ride_card_${ride.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DriverRow(ride)
            RouteRow(ride)
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconText(
                    icon = Icons.Default.Schedule,
                    text = formatDeparture(ride.departureEpochMillis)
                )
                SeatsLeftBadge(seatsLeft = ride.availableSeats)
            }
            IconText(
                icon = Icons.Default.Payments,
                text = if (ride.baseFuelCostRm > 0.0) {
                    "Est. ${formatRinggit(ride.estimatedSplitCostRm)} per person"
                } else {
                    "Cost split shown after booking"
                }
            )
        }
    }
}

@Composable
private fun DriverRow(ride: Ride) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = ride.driverName.ifBlank { "UM driver" },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (ride.driverVerified) {
            Icon(
                imageVector = Icons.Default.Verified,
                contentDescription = "Verified UM member",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun RouteRow(ride: Ride) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = ride.originFaculty,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = "to",
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = ride.destinationZone,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
private fun IconText(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SeatsLeftBadge(seatsLeft: Int) {
    // The last seat is highlighted so riders know to book quickly.
    val lastSeat = seatsLeft == 1
    val container: Color =
        if (lastSeat) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val content: Color =
        if (lastSeat) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.small) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(imageVector = Icons.Default.EventSeat, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(
                text = if (lastSeat) "1 seat left" else "$seatsLeft seats left",
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

internal val previewRides: List<Ride> = listOf(
    Ride(
        id = "preview1",
        driverName = "Aisyah Rahman",
        driverVerified = true,
        originFaculty = "FSKTM",
        destinationZone = "Section 17",
        departureEpochMillis = 1_798_000_000_000L,
        availableSeats = 3,
        totalSeats = 4,
        baseFuelCostRm = 12.0
    ),
    Ride(
        id = "preview2",
        driverName = "Wei Jie Tan",
        driverVerified = true,
        originFaculty = "Engineering",
        destinationZone = "LRT Universiti",
        departureEpochMillis = 1_798_003_600_000L,
        availableSeats = 1,
        totalSeats = 3,
        baseFuelCostRm = 6.0
    )
)

@Preview(showBackground = true)
@Composable
private fun RideCardPreview() {
    MaterialTheme {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            previewRides.forEach { RideCard(ride = it, onClick = {}) }
        }
    }
}
