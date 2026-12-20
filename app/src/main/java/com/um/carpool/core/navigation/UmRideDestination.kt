package com.um.carpool.core.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Every screen route in the app. Each role adds or replaces the screen behind
 * its own route in [UmRideNavHost]; route strings live only here.
 */
object UmRideRoutes {
    const val RIDE_FEED = "rides/feed"
    const val POST_RIDE = "rides/post"
    const val SDG_IMPACT = "sdg/impact"
    const val COMMUTE_SEARCH = "rides/commute-search"
    const val PROFILE = "profile"

    const val RIDE_ID_ARG = "rideId"
    const val RIDE_DETAIL = "rides/detail/{$RIDE_ID_ARG}"

    const val RIDE_TOOLS =
        "rides/tools?pickup={pickup}&destination={destination}&driver={driver}&plate={plate}&capacity={capacity}&passengers={passengers}"

    fun rideDetail(rideId: String): String = "rides/detail/$rideId"

    fun rideTools(
        pickup: String = "",
        destination: String = "",
        driverName: String = "",
        vehiclePlate: String = "",
        capacity: Int = 6,
        passengers: Int = 1
    ): String {
        fun enc(value: String): String = android.net.Uri.encode(value)
        return "rides/tools?pickup=${enc(pickup)}&destination=${enc(destination)}" +
            "&driver=${enc(driverName)}&plate=${enc(vehiclePlate)}" +
            "&capacity=$capacity&passengers=$passengers"
    }
}

/** Tabs shown in the bottom NavigationBar, in display order. */
enum class TopLevelDestination(
    val route: String,
    val label: String,
    val title: String,
    val icon: ImageVector,
    /** Profile draws its own top bar (Role 1's screen), so the shell hides its one. */
    val showsShellTopBar: Boolean = true
) {
    RIDES(UmRideRoutes.RIDE_FEED, "Rides", "Upcoming Rides", Icons.Default.DirectionsCar),
    POST(UmRideRoutes.POST_RIDE, "Offer Ride", "Offer a Ride", Icons.Default.AddCircle),
    IMPACT(UmRideRoutes.SDG_IMPACT, "Impact", "My SDG 13 Impact", Icons.Default.Eco),
    PROFILE(UmRideRoutes.PROFILE, "Profile", "Profile", Icons.Default.Person, showsShellTopBar = false);

    companion object {
        fun fromRoute(route: String?): TopLevelDestination? = entries.firstOrNull { it.route == route }
    }
}
