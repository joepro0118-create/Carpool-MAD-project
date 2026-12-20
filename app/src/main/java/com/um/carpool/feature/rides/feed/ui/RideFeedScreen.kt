package com.um.carpool.feature.rides.feed.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideCatalog
import com.um.carpool.core.model.TimeSlot
import com.um.carpool.core.presentation.EmptyStateView
import com.um.carpool.core.presentation.ErrorStateView
import com.um.carpool.core.presentation.LoadingStateView
import com.um.carpool.core.ui.UmRideTheme
import com.um.carpool.feature.rides.feed.domain.RideFilter
import org.koin.androidx.compose.koinViewModel

/** Entry point used by the NavHost: wires the ViewModel to the stateless screen. */
@Composable
fun RideFeedRoute(
    onRideClick: (Ride) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RideFeedViewModel = koinViewModel(),
    onRideDrawn: (() -> Unit)? = null
) {
    val ridesState by viewModel.rides.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()

    RideFeedScreen(
        ridesState = ridesState,
        filter = filter,
        onPickupFacultySelected = viewModel::onPickupFacultySelected,
        onTimeSlotSelected = viewModel::onTimeSlotSelected,
        onDestinationSelected = viewModel::onDestinationSelected,
        onClearFilters = viewModel::clearFilters,
        onRetry = viewModel::retry,
        onRideClick = onRideClick,
        modifier = modifier,
        onRideDrawn = onRideDrawn
    )
}

@Composable
fun RideFeedScreen(
    ridesState: Resource<List<Ride>>,
    filter: RideFilter,
    onPickupFacultySelected: (String?) -> Unit,
    onTimeSlotSelected: (TimeSlot?) -> Unit,
    onDestinationSelected: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onRideClick: (Ride) -> Unit,
    modifier: Modifier = Modifier,
    onRideDrawn: (() -> Unit)? = null
) {
    Column(modifier = modifier.fillMaxSize()) {
        RideFilterBar(
            filter = filter,
            onPickupFacultySelected = onPickupFacultySelected,
            onTimeSlotSelected = onTimeSlotSelected,
            onDestinationSelected = onDestinationSelected,
            onClearFilters = onClearFilters
        )
        HorizontalDivider()

        Box(modifier = Modifier.weight(1f)) {
            when (ridesState) {
                Resource.Loading -> LoadingStateView(message = "Finding rides...")

                is Resource.Error -> ErrorStateView(
                    title = "Could not load rides",
                    message = ridesState.message,
                    onRetry = onRetry
                )

                is Resource.Success -> {
                    val rides = ridesState.data
                    when {
                        rides.isEmpty() && filter.isActive -> EmptyStateView(
                            icon = Icons.Default.FilterAltOff,
                            title = "No rides match your filters",
                            message = "Try a different faculty, time slot or destination.",
                            actionLabel = "Clear filters",
                            onAction = onClearFilters
                        )

                        rides.isEmpty() -> EmptyStateView(
                            icon = Icons.Default.DirectionsCar,
                            title = "No upcoming rides yet",
                            message = "New rides appear here as soon as a driver posts one."
                        )

                        else -> RideList(rides = rides, onRideClick = onRideClick, onRideDrawn = onRideDrawn)
                    }
                }
            }
        }
    }
}

@Composable
private fun RideList(
    rides: List<Ride>,
    onRideClick: (Ride) -> Unit,
    onRideDrawn: (() -> Unit)?
) {
    val drawProbe = if (onRideDrawn == null) Modifier else Modifier.drawWithContent {
        drawContent()
        onRideDrawn()
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ride_feed_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items = rides, key = { it.id }) { ride ->
            RideCard(ride = ride, onClick = { onRideClick(ride) }, modifier = drawProbe)
        }
    }
}

@Composable
private fun RideFilterBar(
    filter: RideFilter,
    onPickupFacultySelected: (String?) -> Unit,
    onTimeSlotSelected: (TimeSlot?) -> Unit,
    onDestinationSelected: (String?) -> Unit,
    onClearFilters: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("ride_filter_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterDropdown(
            icon = Icons.Default.School,
            anyLabel = "Pickup faculty",
            selected = filter.pickupFaculty,
            options = RideCatalog.PICKUP_FACULTIES,
            optionLabel = { it },
            onSelected = onPickupFacultySelected
        )
        FilterDropdown(
            icon = Icons.Default.Schedule,
            anyLabel = "Time slot",
            selected = filter.timeSlot,
            options = RideCatalog.DISMISSAL_SLOTS,
            optionLabel = { it.label },
            onSelected = onTimeSlotSelected
        )
        FilterDropdown(
            icon = Icons.Default.Place,
            anyLabel = "Destination",
            selected = filter.destinationCorridor,
            options = RideCatalog.DESTINATION_CORRIDORS,
            optionLabel = { it },
            onSelected = onDestinationSelected
        )
        if (filter.isActive) {
            TextButton(onClick = onClearFilters) { Text("Clear") }
        }
    }
}

/** A chip that opens a dropdown menu. The first menu item resets the filter to "Any". */
@Composable
private fun <T> FilterDropdown(
    icon: ImageVector,
    anyLabel: String,
    selected: T?,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelected: (T?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        FilterChip(
            selected = selected != null,
            onClick = { expanded = true },
            label = { Text(selected?.let(optionLabel) ?: anyLabel) },
            leadingIcon = {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
            },
            trailingIcon = {
                Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = null)
            }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Any") },
                onClick = {
                    onSelected(null)
                    expanded = false
                },
                trailingIcon = if (selected == null) {
                    { Icon(Icons.Default.Check, contentDescription = "Selected") }
                } else {
                    null
                }
            )
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    },
                    trailingIcon = if (option == selected) {
                        { Icon(Icons.Default.Check, contentDescription = "Selected") }
                    } else {
                        null
                    }
                )
            }
        }
    }
}

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun RideFeedScreenSuccessPreview() {
    UmRideTheme {
        RideFeedScreen(
            ridesState = Resource.Success(previewRides),
            filter = RideFilter(pickupFaculty = "FSKTM"),
            onPickupFacultySelected = {},
            onTimeSlotSelected = {},
            onDestinationSelected = {},
            onClearFilters = {},
            onRetry = {},
            onRideClick = {}
        )
    }
}

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun RideFeedScreenEmptyPreview() {
    UmRideTheme {
        RideFeedScreen(
            ridesState = Resource.Success(emptyList()),
            filter = RideFilter(),
            onPickupFacultySelected = {},
            onTimeSlotSelected = {},
            onDestinationSelected = {},
            onClearFilters = {},
            onRetry = {},
            onRideClick = {}
        )
    }
}

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun RideFeedScreenErrorPreview() {
    UmRideTheme {
        RideFeedScreen(
            ridesState = Resource.Error("Could not reach the server. Check your connection."),
            filter = RideFilter(),
            onPickupFacultySelected = {},
            onTimeSlotSelected = {},
            onDestinationSelected = {},
            onClearFilters = {},
            onRetry = {},
            onRideClick = {}
        )
    }
}
