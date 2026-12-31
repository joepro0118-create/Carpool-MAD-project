package com.um.carpool.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.um.carpool.core.model.Ride
import com.um.carpool.core.model.RideStatus
import com.um.carpool.feature.ai_sdg.ui.CommuteSearchRoute
import com.um.carpool.feature.ai_sdg.ui.SDG13DashboardRoute
import com.um.carpool.feature.auth.ui.AuthFlowHost
import com.um.carpool.feature.auth.ui.AuthenticatedProfileSummaryScreen
import com.um.carpool.feature.auth.ui.AuthViewModel
import com.um.carpool.feature.cost_safety.domain.ActiveRide
import com.um.carpool.feature.cost_safety.ui.ActiveRideScreen
import com.um.carpool.feature.rides.booking.ui.BookingViewModel
import com.um.carpool.feature.rides.booking.ui.MyRidesRoute
import com.um.carpool.feature.rides.booking.ui.PostRideRoute
import com.um.carpool.feature.rides.booking.ui.RideDetailRoute
import com.um.carpool.feature.rides.pickup.PickupRoute
import com.um.carpool.feature.rides.feed.ui.RideFeedRoute
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** The app's navigation graph. Use [UmRideRoutes] for route names. */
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
                onRideClick = { ride -> navController.navigate(UmRideRoutes.rideDetail(ride.id)) },
                onCommuteSearch = {
                    navController.navigate(UmRideRoutes.COMMUTE_SEARCH) { launchSingleTop = true }
                }
            )
        }

        composable(UmRideRoutes.MY_RIDES) {
            val authState by authViewModel.uiState.collectAsStateWithLifecycle()
            MyRidesRoute(
                userId = authState.authenticatedUid,
                isDriver = authState.userProfile?.vehicleInfo != null,
                onRideClick = { ride ->
                    if (ride.status == RideStatus.IN_PROGRESS) navController.openTripMap(ride)
                    else navController.navigate(UmRideRoutes.rideDetail(ride.id))
                }
            )
        }

        // Role 3: ride posting. After posting, the driver lands on the feed to see their ride.
        composable(UmRideRoutes.POST_RIDE) {
            PostRideRoute(
                onRidePosted = { navController.navigateToTab(TopLevelDestination.RIDES) },
                onOpenProfile = { navController.navigateToTab(TopLevelDestination.PROFILE) }
            )
        }

        composable(UmRideRoutes.SDG_IMPACT) {
            val authState by authViewModel.uiState.collectAsStateWithLifecycle()
            SDG13DashboardRoute(authState.authenticatedUid)
        }

        composable(UmRideRoutes.COMMUTE_SEARCH) {
            CommuteSearchRoute(onRideClick = { ride ->
                navController.navigate(UmRideRoutes.rideDetail(ride.id))
            })
        }

        // Role 1's screen; shares the activity-level AuthViewModel so sign-out works app-wide,
        // and exposes Role 4's "Ride tools" shortcut from the Profile summary.
        composable(UmRideRoutes.PROFILE) {
            val authState by authViewModel.uiState.collectAsStateWithLifecycle()
            AuthFlowHost(
                viewModel = authViewModel,
                authenticatedContent = { profile, email, onVehicle, onLogout ->
                    val vehicle = profile?.vehicleInfo
                    AuthenticatedProfileSummaryScreen(
                        profile = profile,
                        emailFallback = email,
                        onRegisterOrUpdateVehicle = onVehicle,
                        onLogout = onLogout,
                        onEditProfile = authViewModel::openProfileEditor,
                        onRiderGenderChanged = authViewModel::updateRiderGender,
                        isSavingRiderGender = authState.isSavingRiderGender,
                        riderGenderError = authState.riderGenderError,
                        onOpenTripTools = {
                            navController.navigate(
                                UmRideRoutes.rideTools(
                                    driverName = if (vehicle == null) "" else profile.fullName,
                                    vehiclePlate = vehicle?.licensePlate.orEmpty(),
                                    capacity = vehicle?.seatCapacity ?: 6
                                )
                            )
                        }
                    )
                }
            )
        }

        // Role 3 + Role 4: ride details, atomic seat booking, and launch into Map/Cost-Split/SOS tools.
        composable(
            route = UmRideRoutes.RIDE_DETAIL,
            arguments = listOf(navArgument(UmRideRoutes.RIDE_ID_ARG) { type = NavType.StringType })
        ) { entry ->
            RideDetailRoute(
                rideId = entry.arguments?.getString(UmRideRoutes.RIDE_ID_ARG).orEmpty(),
                onOpenPickup = navController::openTripMap,
                onOpenRideTools = navController::openTripTools,
                onTripCompleted = {}
            )
        }

        composable(
            route = UmRideRoutes.RIDE_PICKUP,
            arguments = listOf(navArgument(UmRideRoutes.RIDE_ID_ARG) { type = NavType.StringType })
        ) { entry ->
            val rideId = entry.arguments?.getString(UmRideRoutes.RIDE_ID_ARG).orEmpty()
            PickupRoute(
                rideId = rideId,
                onOpenRideTools = navController::openTripTools,
                onTripCompleted = {
                    navController.navigate("rides/detail/$rideId") {
                        popUpTo(UmRideRoutes.RIDE_PICKUP) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        // Role 4: Active ride map, dynamic fuel/toll cost splitter, live trip share, and UM Security SOS.
        composable(
            route = UmRideRoutes.RIDE_TOOLS,
            arguments = listOf(
                navArgument("pickup") { type = NavType.StringType; defaultValue = "" },
                navArgument("destination") { type = NavType.StringType; defaultValue = "" },
                navArgument("driver") { type = NavType.StringType; defaultValue = "" },
                navArgument("plate") { type = NavType.StringType; defaultValue = "" },
                navArgument("capacity") { type = NavType.IntType; defaultValue = 6 },
                navArgument("passengers") { type = NavType.IntType; defaultValue = 1 },
                navArgument(UmRideRoutes.RIDE_ID_ARG) { type = NavType.StringType; defaultValue = "" }
            )
        ) { entry ->
            val args = entry.arguments
            val rideId = args?.getString(UmRideRoutes.RIDE_ID_ARG)
            val (bookedRide, driverVehicle) = if (!rideId.isNullOrBlank()) {
                val booking: BookingViewModel = koinViewModel(key = rideId) { parametersOf(rideId) }
                val trip by booking.uiState.collectAsStateWithLifecycle()
                val vehicle by booking.rideVehicle.collectAsStateWithLifecycle()
                val ride = trip.ride.dataOrNull()
                if (ride?.status == RideStatus.COMPLETED) {
                    LaunchedEffect(entry) { 
                        navController.navigate("rides/detail/$rideId") {
                            popUpTo(UmRideRoutes.RIDE_TOOLS) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                    return@composable
                }
                if (trip.canSeeVehicle) ride to vehicle else null to null
            } else null to null
            ActiveRideScreen(
                initialRide = ActiveRide(
                    pickup = args?.getString("pickup").orEmpty(),
                    destination = args?.getString("destination").orEmpty(),
                    driverName = args?.getString("driver").orEmpty(),
                    vehiclePlate = args?.getString("plate").orEmpty(),
                    passengerCapacity = args?.getInt("capacity") ?: 6,
                    passengerCount = args?.getInt("passengers") ?: 1
                ),
                onBack = { navController.popBackStack() },
                bookedRide = bookedRide,
                driverVehicle = driverVehicle
            )
        }
    }
}

private fun NavHostController.returnToRides(tripEntry: NavBackStackEntry) {
    if (currentBackStackEntry == tripEntry) {
        popBackStack(UmRideRoutes.RIDE_FEED, inclusive = false)
    }
}

private fun NavHostController.openTripMap(ride: Ride) {
    navigate(UmRideRoutes.ridePickup(ride.id)) { launchSingleTop = true }
}

private fun NavHostController.openTripTools(ride: Ride) {
    val capacity = ride.totalSeats.coerceIn(1, 6)
    navigate(
        UmRideRoutes.rideTools(
            pickup = ride.originFaculty,
            destination = ride.destinationZone,
            driverName = ride.driverName,
            capacity = capacity,
            passengers = (ride.checkedInPassengerCount ?: ride.bookedSeats.coerceAtLeast(1)).coerceAtMost(capacity),
            rideId = ride.id
        )
    )
}
