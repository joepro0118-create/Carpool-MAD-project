package com.um.carpool.feature.rides.feed.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.um.carpool.core.ui.CampusBanner
import com.um.carpool.core.ui.ChoiceChip
import com.um.carpool.core.ui.UmRideTheme
import com.um.carpool.feature.auth.domain.model.CampusCatalog
import com.um.carpool.feature.rides.feed.domain.RideFilter
import org.koin.androidx.compose.koinViewModel

/** Entry point used by the NavHost: wires the ViewModel to the stateless screen. */
@Composable
fun RideFeedRoute(
    onRideClick: (Ride) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RideFeedViewModel = koinViewModel(),
    onCommuteSearch: (() -> Unit)? = null,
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
        onGenderPreferenceSelected = viewModel::onGenderPreferenceSelected,
        onClearFilters = viewModel::clearFilters,
        onRetry = viewModel::retry,
        onRideClick = onRideClick,
        modifier = modifier,
        onCommuteSearch = onCommuteSearch,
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
    onGenderPreferenceSelected: (String?) -> Unit = {},
    onCommuteSearch: (() -> Unit)? = null,
    onRideDrawn: (() -> Unit)? = null
) {
    val drawProbe = if (onRideDrawn == null) Modifier else Modifier.drawWithContent {
        drawContent()
        onRideDrawn()
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("ride_feed_list"),
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (onCommuteSearch != null) {
            item { CommuteSearchCard(onCommuteSearch) }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Upcoming rides",
                        modifier = Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge
                    )
                    if (ridesState is Resource.Success && ridesState.data.isNotEmpty()) {
                        val count = ridesState.data.size
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            Text(
                                if (count == 1) "1 ride" else "$count rides",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
                RideFilterBar(
                    filter = filter,
                    onPickupFacultySelected = onPickupFacultySelected,
                    onTimeSlotSelected = onTimeSlotSelected,
                    onDestinationSelected = onDestinationSelected,
                    onGenderPreferenceSelected = onGenderPreferenceSelected,
                    onClearFilters = onClearFilters
                )
            }
        }
        when (ridesState) {
            Resource.Loading -> item { LoadingStateView(message = "Finding rides...") }
            is Resource.Error -> item {
                ErrorStateView(title = "Could not load rides", message = ridesState.message, onRetry = onRetry)
            }
            is Resource.Success -> if (ridesState.data.isEmpty()) {
                item {
                    if (filter.isActive) {
                        EmptyStateView(
                            icon = Icons.Default.FilterAltOff,
                            title = "No rides match your filters",
                            message = "Try a different faculty, time slot or destination.",
                            actionLabel = "Clear filters",
                            onAction = onClearFilters
                        )
                    } else {
                        EmptyStateView(
                            icon = Icons.Default.DirectionsCar,
                            title = "No upcoming rides yet",
                            message = "New rides appear here as soon as a driver posts one."
                        )
                    }
                }
            } else {
                items(items = ridesState.data, key = { it.id }) { ride ->
                    RideCard(ride = ride, onClick = { onRideClick(ride) }, modifier = drawProbe)
                }
            }
        }
    }
}

@Composable
private fun CommuteSearchCard(onOpen: () -> Unit) {
    CampusBanner(title = "Find a carpool") {
        Button(
            onClick = onOpen,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1255DE), contentColor = Color.White),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(17.dp))
            Text(
                "Commute search",
                modifier = Modifier.padding(start = 5.dp),
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun RideFilterBar(
    filter: RideFilter,
    onPickupFacultySelected: (String?) -> Unit,
    onTimeSlotSelected: (TimeSlot?) -> Unit,
    onDestinationSelected: (String?) -> Unit,
    onGenderPreferenceSelected: (String?) -> Unit,
    onClearFilters: () -> Unit
) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ride_filter_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterDropdown(
            icon = Icons.Default.School,
            anyLabel = "Pickup",
            selected = filter.pickupFaculty,
            options = RideCatalog.PICKUP_FACULTIES,
            optionLabel = { it },
            onSelected = onPickupFacultySelected
        )
        FilterDropdown(
            icon = Icons.Default.Schedule,
            anyLabel = "Time",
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
        FilterDropdown(
            icon = Icons.Default.People,
            anyLabel = "Gender",
            selected = filter.genderPreference,
            options = CampusCatalog.GENDER_PREFERENCES,
            optionLabel = { it },
            onSelected = onGenderPreferenceSelected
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
        ChoiceChip(
            label = selected?.let(optionLabel) ?: anyLabel,
            selected = selected != null,
            onClick = { expanded = true },
            leadingIcon = {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
            },
            trailingIcon = {
                Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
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
            onRideClick = {},
            onCommuteSearch = {}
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
