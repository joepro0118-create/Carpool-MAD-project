package com.um.carpool.core.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Eco
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.um.carpool.core.presentation.EmptyStateView
import com.um.carpool.feature.auth.ui.AuthFlowHost
import com.um.carpool.feature.auth.ui.AuthViewModel
import com.um.carpool.feature.rides.feed.ui.RideFeedRoute

/**
 * The app's navigation graph.
 *
 * Integration guide for other roles: replace the placeholder inside your route's
 * `composable { }` block with your screen. Do not rename routes; use [UmRideRoutes].
 */
@Composable
fun UmRideNavHost(
    navController: NavHostController,
    authViewModel: AuthViewModel,
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = navController,
        startDestination = UmRideRoutes.RIDE_FEED,
        modifier = modifier
    ) {
        composable(UmRideRoutes.RIDE_FEED) {
            RideFeedRoute(
                onRideClick = { ride -> navController.navigate(UmRideRoutes.rideDetail(ride.id)) }
            )
        }

        // Role 3: replace with PostRideScreen.
        composable(UmRideRoutes.POST_RIDE) {
            EmptyStateView(
                icon = Icons.Default.AddCircle,
                title = "Offer a ride",
                message = "Ride posting is coming soon."
            )
        }

        // Role 5: replace with SDG13DashboardScreen.
        composable(UmRideRoutes.SDG_IMPACT) {
            EmptyStateView(
                icon = Icons.Default.Eco,
                title = "Your climate impact",
                message = "Your CO2 savings and the faculty leaderboard are coming soon."
            )
        }

        // Role 1's screen; shares the activity-level AuthViewModel so sign-out works app-wide.
        composable(UmRideRoutes.PROFILE) {
            AuthFlowHost(viewModel = authViewModel)
        }

        // Role 3 / Role 4: replace with the booking and ride detail screen.
        composable(
            route = UmRideRoutes.RIDE_DETAIL,
            arguments = listOf(navArgument(UmRideRoutes.RIDE_ID_ARG) { type = NavType.StringType })
        ) {
            EmptyStateView(
                icon = Icons.Default.Construction,
                title = "Ride details",
                message = "Seat booking for this ride is coming soon."
            )
        }
    }
}
