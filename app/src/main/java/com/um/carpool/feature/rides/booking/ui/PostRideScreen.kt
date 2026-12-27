package com.um.carpool.feature.rides.booking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.RideCatalog
import com.um.carpool.core.presentation.EmptyStateView
import com.um.carpool.core.presentation.ErrorStateView
import com.um.carpool.core.presentation.LoadingStateView
import com.um.carpool.core.ui.ChoiceChip
import com.um.carpool.core.ui.PrimaryButton
import com.um.carpool.core.ui.SectionCard
import com.um.carpool.core.ui.UmRideTheme
import com.um.carpool.feature.auth.domain.model.CampusCatalog
import com.um.carpool.feature.auth.domain.model.UserProfile
import com.um.carpool.feature.auth.domain.model.VehicleInfo
import com.um.carpool.feature.cost_safety.domain.CostCalculator
import com.um.carpool.feature.rides.feed.domain.CAMPUS_ZONE
import com.um.carpool.feature.rides.feed.ui.formatRinggit
import org.koin.androidx.compose.koinViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFormatter = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)
private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** Entry point used by the NavHost. */
@Composable
fun PostRideRoute(
    onRidePosted: (rideId: String) -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PostRideViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (state.profile is Resource.Success && !state.hasVehicle) {
            viewModel.loadProfile()
        }
    }

    LaunchedEffect(state.postedRideId) {
        state.postedRideId?.let { rideId ->
            onRidePosted(rideId)
            viewModel.onPostedHandled()
        }
    }

    PostRideScreen(
        state = state,
        onRetryProfile = viewModel::loadProfile,
        onOpenProfile = onOpenProfile,
        onPickupFacultySelected = viewModel::onPickupFacultySelected,
        onDestinationSelected = viewModel::onDestinationSelected,
        onDateSelected = viewModel::onDateSelected,
        onTimeSelected = viewModel::onTimeSelected,
        onSeatsSelected = viewModel::onSeatsSelected,
        onGenderPreferenceSelected = viewModel::onGenderPreferenceSelected,
        onSubmit = viewModel::submit,
        modifier = modifier,
        onDistanceChanged = viewModel::onDistanceChanged,
        onTollsChanged = viewModel::onTollsChanged
    )
}

@Composable
fun PostRideScreen(
    state: PostRideUiState,
    onRetryProfile: () -> Unit,
    onOpenProfile: () -> Unit,
    onPickupFacultySelected: (String) -> Unit,
    onDestinationSelected: (String) -> Unit,
    onDateSelected: (LocalDate) -> Unit,
    onTimeSelected: (LocalTime) -> Unit,
    onSeatsSelected: (Int) -> Unit,
    onGenderPreferenceSelected: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    onDistanceChanged: (String) -> Unit = {},
    onTollsChanged: (String) -> Unit = {}
) {
    when (val profile = state.profile) {
        Resource.Loading -> LoadingStateView(modifier = modifier, message = "Loading your profile...")

        is Resource.Error -> ErrorStateView(
            title = "Could not open ride posting",
            message = profile.message,
            onRetry = onRetryProfile,
            modifier = modifier
        )

        is Resource.Success -> if (!state.hasVehicle) {
            EmptyStateView(
                icon = Icons.Default.DirectionsCar,
                title = "Register your vehicle first",
                message = "Add your car model, plate and seat count in Profile before offering a ride.",
                actionLabel = "Go to Profile",
                onAction = onOpenProfile,
                modifier = modifier
            )
        } else {
            PostRideForm(
                state = state,
                onPickupFacultySelected = onPickupFacultySelected,
                onDestinationSelected = onDestinationSelected,
                onDateSelected = onDateSelected,
                onTimeSelected = onTimeSelected,
                onSeatsSelected = onSeatsSelected,
                onGenderPreferenceSelected = onGenderPreferenceSelected,
                onSubmit = onSubmit,
                onDistanceChanged = onDistanceChanged,
                onTollsChanged = onTollsChanged,
                modifier = modifier
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostRideForm(
    state: PostRideUiState,
    onPickupFacultySelected: (String) -> Unit,
    onDestinationSelected: (String) -> Unit,
    onDateSelected: (LocalDate) -> Unit,
    onTimeSelected: (LocalTime) -> Unit,
    onSeatsSelected: (Int) -> Unit,
    onGenderPreferenceSelected: (String) -> Unit,
    onSubmit: () -> Unit,
    onDistanceChanged: (String) -> Unit,
    onTollsChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("post_ride_form"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SectionCard(title = "Route") {
            SelectField(
                label = "Pickup faculty",
                icon = Icons.Default.School,
                selected = state.pickupFaculty,
                options = RideCatalog.PICKUP_FACULTIES,
                error = state.errors.pickupFaculty,
                onSelected = onPickupFacultySelected
            )
            SelectField(
                label = "Destination",
                icon = Icons.Default.Place,
                selected = state.destination,
                options = RideCatalog.DESTINATION_CORRIDORS,
                error = state.errors.destination,
                onSelected = onDestinationSelected
            )
        }

        SectionCard(title = "Departure") {
            OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = state.departureDate?.format(dateFormatter) ?: "Choose date",
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RideCatalog.DISMISSAL_SLOTS.forEach { slot ->
                    val slotTime = LocalTime.of(slot.hourOfDay, 0)
                    ChoiceChip(slot.label, state.departureTime == slotTime, { onTimeSelected(slotTime) })
                }
                val customTime = state.departureTime?.takeIf { time ->
                    RideCatalog.DISMISSAL_SLOTS.none { it.hourOfDay == time.hour && time.minute == 0 }
                }
                ChoiceChip(
                    label = customTime?.format(timeFormatter) ?: "Other time",
                    selected = customTime != null,
                    onClick = { showTimePicker = true },
                    leadingIcon = {
                        Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                )
            }
            state.errors.departure?.let { ErrorText(it) }
        }

        SectionCard(title = "Seats offered") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..state.maxSeats).forEach { count ->
                    ChoiceChip(count.toString(), state.seats == count, { onSeatsSelected(count) })
                }
            }
            state.errors.seats?.let { ErrorText(it) }
        }

        SectionCard(title = "Fare estimate") {
            OutlinedTextField(
                value = state.distance,
                onValueChange = onDistanceChanged,
                label = { Text("Estimated road distance (km)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = state.errors.distance != null,
                supportingText = state.errors.distance?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = state.tolls,
                onValueChange = onTollsChanged,
                label = { Text("Estimated tolls (RM, optional)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = state.errors.tolls != null,
                supportingText = state.errors.tolls?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            val distance = state.distanceKm
            val tolls = state.tollsRm
            if (distance != null && tolls != null) {
                val fare = CostCalculator.calculate(distance, tolls, passengers = 1)
                Text("${formatRinggit(fare.perPersonRm.toDouble())} each with one passenger")
            }
        }

        SectionCard(title = "Who can join") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CampusCatalog.GENDER_PREFERENCES.forEach { preference ->
                    ChoiceChip(
                        label = preference,
                        selected = state.genderPreference == preference,
                        onClick = { onGenderPreferenceSelected(preference) }
                    )
                }
            }
        }

        state.submitError?.let { ErrorText(it) }

        PrimaryButton(
            onClick = onSubmit,
            enabled = !state.isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("post_ride_submit")
        ) {
            if (state.isSubmitting) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Posting...", modifier = Modifier.padding(start = 12.dp))
            } else {
                Text("Post ride")
            }
        }
    }

    if (showDatePicker) {
        DepartureDatePickerDialog(
            initialDate = state.departureDate,
            onDismiss = { showDatePicker = false },
            onConfirm = { date ->
                onDateSelected(date)
                showDatePicker = false
            }
        )
    }
    if (showTimePicker) {
        DepartureTimePickerDialog(
            initialTime = state.departureTime,
            onDismiss = { showTimePicker = false },
            onConfirm = { time ->
                onTimeSelected(time)
                showTimePicker = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectField(
    label: String,
    icon: ImageVector,
    selected: String,
    options: List<String>,
    error: String?,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            leadingIcon = { Icon(icon, contentDescription = null) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DepartureDatePickerDialog(
    initialDate: LocalDate?,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    // The Material DatePicker works in UTC midnights, so dates are converted with UTC
    // while "today" is taken from campus time.
    val todayUtcMillis = LocalDate.now(CAMPUS_ZONE).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = (initialDate ?: LocalDate.now(CAMPUS_ZONE))
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= todayUtcMillis
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onConfirm(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                }
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) {
        DatePicker(state = pickerState)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DepartureTimePickerDialog(
    initialTime: LocalTime?,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit
) {
    val start = initialTime ?: LocalTime.of(17, 0)
    val pickerState = rememberTimePickerState(
        initialHour = start.hour,
        initialMinute = start.minute,
        is24Hour = false
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Departure time") },
        text = { TimePicker(state = pickerState) },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(pickerState.hour, pickerState.minute)) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ErrorText(text: String) {
    Text(text = text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun PostRideScreenPreview() {
    UmRideTheme {
        PostRideScreen(
            state = PostRideUiState(
                profile = Resource.Success(
                    UserProfile(
                        uid = "u1",
                        fullName = "Aisyah Rahman",
                        faculty = "FSKTM",
                        residentialZone = "KK12",
                        vehicleInfo = VehicleInfo(model = "Perodua Myvi", licensePlate = "WXY 1234", seatCapacity = 4)
                    )
                ),
                pickupFaculty = "FSKTM",
                departureDate = LocalDate.of(2026, 12, 22),
                departureTime = LocalTime.of(17, 0),
                seats = 3
            ),
            onRetryProfile = {},
            onOpenProfile = {},
            onPickupFacultySelected = {},
            onDestinationSelected = {},
            onDateSelected = {},
            onTimeSelected = {},
            onSeatsSelected = {},
            onGenderPreferenceSelected = {},
            onSubmit = {}
        )
    }
}

@Preview(showBackground = true, heightDp = 400)
@Composable
private fun PostRideNoVehiclePreview() {
    UmRideTheme {
        PostRideScreen(
            state = PostRideUiState(profile = Resource.Success(UserProfile(uid = "u1", fullName = "Aisyah"))),
            onRetryProfile = {},
            onOpenProfile = {},
            onPickupFacultySelected = {},
            onDestinationSelected = {},
            onDateSelected = {},
            onTimeSelected = {},
            onSeatsSelected = {},
            onGenderPreferenceSelected = {},
            onSubmit = {}
        )
    }
}
