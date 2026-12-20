package com.um.carpool

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.um.carpool.feature.auth.ui.AuthFlowHost
import com.um.carpool.feature.auth.ui.AuthenticatedProfileSummaryScreen
import com.um.carpool.feature.cost_safety.domain.ActiveRide
import com.um.carpool.feature.cost_safety.ui.ActiveRideScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AuthFlowHost(authenticatedContent = { profile, email, onVehicle, onLogout ->
                        var showRideTools by rememberSaveable(profile?.uid) { mutableStateOf(false) }
                        if (showRideTools) {
                            val vehicle = profile?.vehicleInfo
                            ActiveRideScreen(
                                initialRide = ActiveRide(
                                    driverName = if (vehicle == null) "" else profile?.fullName.orEmpty(),
                                    vehiclePlate = vehicle?.licensePlate.orEmpty(),
                                    passengerCapacity = vehicle?.seatCapacity ?: 6
                                ),
                                onBack = { showRideTools = false }
                            )
                        } else {
                            AuthenticatedProfileSummaryScreen(
                                profile = profile,
                                emailFallback = email,
                                onRegisterOrUpdateVehicle = onVehicle,
                                onLogout = onLogout,
                                onOpenTripTools = { showRideTools = true }
                            )
                        }
                    })
                }
            }
        }
    }
}
