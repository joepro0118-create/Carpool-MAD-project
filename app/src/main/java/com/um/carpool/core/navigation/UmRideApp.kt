package com.um.carpool.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.um.carpool.core.ui.IconBadge
import com.um.carpool.core.ui.MemberAvatar
import com.um.carpool.core.ui.RideTopBar
import com.um.carpool.feature.auth.ui.AuthFlowHost
import com.um.carpool.feature.auth.ui.AuthScreenStep
import com.um.carpool.feature.auth.ui.AuthViewModel
import org.koin.androidx.compose.koinViewModel

/**
 * Root composable. Shows Role 1's auth flow until the user is signed in with a
 * complete profile, then the main tabbed shell.
 *
 * The AuthViewModel is created here (activity scope) and shared with the Profile
 * tab, so signing out from Profile immediately returns the whole app to Login.
 */
@Composable
fun UmRideApp(
    authViewModel: AuthViewModel = koinViewModel()
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    // Hoisted above the auth gate so tab history survives Profile's
    // "update vehicle" step, which briefly leaves the AUTHENTICATED state.
    val navController = rememberNavController()

    if (authState.currentStep == AuthScreenStep.AUTHENTICATED) {
        UmRideMainScaffold(authViewModel = authViewModel, navController = navController)
    } else {
        AuthFlowHost(viewModel = authViewModel)
    }
}

@Composable
fun UmRideMainScaffold(
    authViewModel: AuthViewModel,
    navController: NavHostController
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentTab = TopLevelDestination.fromRoute(currentDestination?.route)
    val detailTitle = when (currentDestination?.route) {
        UmRideRoutes.RIDE_DETAIL -> "Ride Details"
        UmRideRoutes.RIDE_PICKUP -> "Trip map"
        UmRideRoutes.COMMUTE_SEARCH -> "Commute assistant"
        else -> null
    }

    Scaffold(
        topBar = {
            when {
                currentTab == TopLevelDestination.RIDES -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().statusBarsPadding()
                            .padding(start = 20.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconBadge(
                            Icons.Rounded.DirectionsCar,
                            Modifier.size(36.dp),
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.onPrimary
                        )
                        Text(currentTab.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        IconButton(
                            onClick = { navController.navigateToTab(TopLevelDestination.PROFILE) },
                            modifier = Modifier.semantics { contentDescription = "Open profile" }
                        ) {
                            MemberAvatar(authState.userProfile?.fullName.orEmpty())
                        }
                    }
                }
                currentTab?.showsShellTopBar == true -> RideTopBar(currentTab.title)
                detailTitle != null -> RideTopBar(
                    title = detailTitle,
                    onBack = { navController.popBackStack() }
                )
            }
        },
        bottomBar = {
            val colors = MaterialTheme.colorScheme
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = colors.surfaceContainerLow,
                shadowElevation = 6.dp
            ) {
                NavigationBar(
                    modifier = Modifier.navigationBarsPadding().height(74.dp).testTag("bottom_nav"),
                    containerColor = colors.surfaceContainerLow,
                    windowInsets = WindowInsets(0, 0, 0, 0)
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navController.navigateToTab(destination) },
                            icon = {
                                if (destination == TopLevelDestination.POST) {
                                    Icon(
                                        Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.background(colors.primary, CircleShape)
                                            .padding(5.dp).size(24.dp),
                                        tint = colors.onPrimary
                                    )
                                } else {
                                    Icon(destination.icon, contentDescription = null)
                                }
                            },
                            label = { Text(destination.label, style = MaterialTheme.typography.labelMedium) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.onPrimaryContainer,
                                selectedTextColor = colors.primary,
                                indicatorColor = if (destination == TopLevelDestination.POST) Color.Transparent else colors.primaryContainer,
                                unselectedIconColor = colors.onSurfaceVariant,
                                unselectedTextColor = colors.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        UmRideNavHost(
            navController = navController,
            authViewModel = authViewModel,
            // Consuming the insets stops screens with their own Scaffold (Profile)
            // from adding the status bar padding a second time.
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        )
    }
}

/** Standard bottom-nav behaviour: one copy of each tab, and each tab keeps its scroll state. */
internal fun NavHostController.navigateToTab(destination: TopLevelDestination) {
    // A tab tap from one of its detail screens should return to the tab's list.
    if (TopLevelDestination.fromRoute(currentDestination?.route) == null &&
        popBackStack(destination.route, inclusive = false)
    ) return
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
