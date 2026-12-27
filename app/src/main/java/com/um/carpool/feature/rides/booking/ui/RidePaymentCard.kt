package com.um.carpool.feature.rides.booking.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.um.carpool.core.common.Resource
import com.um.carpool.core.model.Ride
import com.um.carpool.core.ui.SectionCard
import com.um.carpool.feature.rides.booking.domain.RidePaymentAction
import com.um.carpool.feature.rides.booking.domain.RidePaymentRepository
import com.um.carpool.feature.rides.booking.domain.RidePaymentStatus
import com.um.carpool.feature.rides.feed.ui.formatRinggit
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun RidePaymentCard(ride: Ride, userId: String) {
    val repository = koinInject<RidePaymentRepository>()
    val isDriver = ride.driverId == userId
    val scope = rememberCoroutineScope()
    var retry by remember(ride.id) { mutableStateOf(0) }
    var submitting by remember(ride.id) { mutableStateOf(false) }
    var actionError by remember(ride.id) { mutableStateOf<String?>(null) }
    val payments by remember(ride.id, userId, repository, retry) {
        repository.observeRidePayments(ride, userId)
    }.collectAsStateWithLifecycle(initialValue = Resource.Loading)

    SectionCard(title = "Payment") {
        when (val result = payments) {
            Resource.Loading -> Text("Loading payment status…")
            is Resource.Error -> {
                Text(result.message)
                TextButton(onClick = { retry++ }) { Text("Retry") }
            }
            is Resource.Success -> {
                if (result.data.isEmpty()) Text("No passenger payments for this ride.")
                if (result.data.any { it.status != RidePaymentStatus.NO_SHOW && (it.shareRm ?: 0.0) > 0.0 }) {
                    Text("Record payments made outside UM-Ride.")
                }
                result.data.forEach { payment ->
                    val share = payment.shareRm
                    val noShow = payment.status == RidePaymentStatus.NO_SHOW
                    val action = when (payment.status) {
                        RidePaymentStatus.PENDING -> RidePaymentAction.REPORT.takeUnless { isDriver }
                        RidePaymentStatus.REPORTED -> RidePaymentAction.CONFIRM.takeIf { isDriver }
                        RidePaymentStatus.CONFIRMED, RidePaymentStatus.NO_SHOW -> null
                    }.takeIf { (share ?: 0.0) > 0.0 }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (isDriver) Text(payment.riderName, style = MaterialTheme.typography.titleMedium)
                        if (!noShow && share != null && share > 0.0) {
                            Text("Final fare ${formatRinggit(share)}")
                        }
                        Text(
                            when {
                                noShow -> "No fare due · missed check-in"
                                share == 0.0 -> "No fare due"
                                payment.status == RidePaymentStatus.REPORTED -> "Payment reported"
                                payment.status == RidePaymentStatus.CONFIRMED -> "Payment confirmed"
                                else -> "Awaiting payment"
                            }
                        )
                        if (action != null) {
                            OutlinedButton(
                                onClick = {
                                    submitting = true
                                    actionError = null
                                    scope.launch {
                                        try {
                                            repository.updateRidePayment(ride.id, payment.riderId, action)
                                                .onFailure { actionError = it.message ?: "Could not save payment status." }
                                        } finally {
                                            submitting = false
                                        }
                                    }
                                },
                                enabled = !submitting,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (action == RidePaymentAction.REPORT) "Mark as paid" else "Confirm received")
                            }
                        }
                    }
                }
            }
        }
        actionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
