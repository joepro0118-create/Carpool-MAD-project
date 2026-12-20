package com.um.carpool.core.navigation

import androidx.compose.material.icons.Icons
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
import com.um.carpool.feature.rides.booking.ui.PostRideRoute
import com.um.carpool.feature.rides.booking.ui.RideDetailRoute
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

        // Role 3: ride posting. After posting, the driver lands on the feed to see their ride.
        composable(UmRideRoutes.POST_RIDE) {
            PostRideRoute(
                onRidePosted = { navController.navigateToTab(TopLevelDestination.RIDES) },
                onOpenProfile = { navController.navigateToTab(TopLevelDestination.PROFILE) }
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

        // Role 3: ride details and atomic seat booking. Role 4 can add the map and cost split here.
        composable(
            route = UmRideRoutes.RIDE_DETAIL,
            arguments = listOf(navArgument(UmRideRoutes.RIDE_ID_ARG) { type = NavType.StringType })
        ) { backStackEntry ->
            RideDetailRoute(rideId = backStackEntry.arguments?.getString(UmRideRoutes.RIDE_ID_ARG).orEmpty())
        }
    }
}
