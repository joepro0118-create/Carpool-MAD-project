package com.um.carpool.feature.rides.booking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.um.carpool.core.model.Ride
import com.um.carpool.core.ui.PrimaryButton
import com.um.carpool.feature.cost_safety.domain.CostCalculator
import com.um.carpool.feature.rides.booking.domain.RideLifecycleAction
import com.um.carpool.feature.rides.feed.ui.formatRinggit
import java.math.BigDecimal

internal val RideLifecycleAction.label: String
    get() = when (this) {
        RideLifecycleAction.START -> "Start ride"
        RideLifecycleAction.COMPLETE -> "Complete ride"
        RideLifecycleAction.CANCEL_RIDE -> "Cancel ride"
        RideLifecycleAction.CANCEL_BOOKING -> "Cancel booking"
    }

@Composable
internal fun RideLifecycleDialog(
    ride: Ride,
    state: RideLifecycleDialogState,
    canConfirm: Boolean,
    onConfirm: (Double?) -> Unit,
    onDismiss: () -> Unit,
    startBlockedReason: String? = null
) {
    val blockedReason = startBlockedReason.takeIf { state.action == RideLifecycleAction.START }
    val completing = state.action == RideLifecycleAction.COMPLETE
    val cancelling = state.action == RideLifecycleAction.CANCEL_RIDE ||
        state.action == RideLifecycleAction.CANCEL_BOOKING
    var distance by rememberSaveable(ride.id, state.action) {
        mutableStateOf(ride.estimatedDistanceKm.takeIf { it > 0 }?.toString().orEmpty())
    }
    val kilometres = CostCalculator.parseAmount(distance)?.takeIf { it.toDouble() * 192 >= 0.5 }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = !state.isSubmitting,
            dismissOnClickOutside = !state.isSubmitting
        ),
        title = { Text("${state.action.label}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state.action) {
                    RideLifecycleAction.COMPLETE -> {
                        Text("The final fare and Impact credits use the road distance and checked-in passengers.")
                        OutlinedTextField(
                            value = distance,
                            onValueChange = { distance = it },
                            label = { Text("Road distance (km)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            enabled = canConfirm && !state.isSubmitting
                        )
                        val passengerCount = ride.checkedInPassengerCount
                        if (kilometres != null && passengerCount != null) {
                            val fare = CostCalculator.calculate(
                                kilometres, BigDecimal.valueOf(ride.tollsRm), passengerCount
                            )
                            Text("Final share ${formatRinggit(fare.perPersonRm.toDouble())} per person")
                            Text("Includes ${formatRinggit(ride.tollsRm)} in tolls.")
                        }
                    }
                    RideLifecycleAction.START -> {
                        if (blockedReason != null) {
                            Text(blockedReason, color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Only checked-in passengers count toward the final fare and Impact.")
                            Text("Starting the ride closes booking and check-in.")
                        }
                    }
                    RideLifecycleAction.CANCEL_RIDE ->
                        Text("This offer will be removed from the rides feed. Booked passengers will see it as cancelled in My Rides.")
                    RideLifecycleAction.CANCEL_BOOKING ->
                        Text("Your seat will become available and this ride will be removed from My Rides.")
                }
                if (state.isSubmitting) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                state.errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            val enabled = canConfirm && blockedReason == null && !state.isSubmitting && (!completing || kilometres != null)
            if (cancelling) {
                Button(
                    onClick = { onConfirm(null) },
                    enabled = enabled,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(state.action.label) }
            } else {
                PrimaryButton(
                onClick = { onConfirm(kilometres?.toDouble().takeIf { completing }) },
                    enabled = enabled
                ) { Text(state.action.label) }
            }
        },
        dismissButton = {
            val dismissLabel = when (state.action) {
                RideLifecycleAction.CANCEL_RIDE -> "Keep ride"
                RideLifecycleAction.CANCEL_BOOKING -> "Keep booking"
                else -> "Cancel"
            }
            TextButton(onClick = onDismiss, enabled = !state.isSubmitting) { Text(dismissLabel) }
        }
    )
}
