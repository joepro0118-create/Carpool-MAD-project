package com.um.carpool.core.navigation

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UmRideMainScaffold(
    authViewModel: AuthViewModel,
    navController: NavHostController
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentTab = TopLevelDestination.fromRoute(currentDestination?.route)
    val isDetailScreen = currentTab == null && currentDestination != null

    Scaffold(
        topBar = {
            when {
                currentTab?.showsShellTopBar == true -> CenterAlignedTopAppBar(
                    title = { Text(currentTab.title, fontWeight = FontWeight.SemiBold) },
                    actions = {
                        if (currentTab == TopLevelDestination.RIDES) {
                            TextButton(onClick = {
                                navController.navigate(UmRideRoutes.COMMUTE_SEARCH) { launchSingleTop = true }
                            }) { Text("Commute search") }
                        }
                    }
                )

                isDetailScreen -> CenterAlignedTopAppBar(
                    title = {
                        val title = if (currentDestination.route == UmRideRoutes.COMMUTE_SEARCH) {
                            "Commute assistant"
                        } else {
                            "Ride Details"
                        }
                        Text(title, fontWeight = FontWeight.SemiBold)
                    },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        },
        bottomBar = {
            NavigationBar(modifier = Modifier.testTag("bottom_nav")) {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = currentDestination?.hierarchy?.any { it.route == destination.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navController.navigateToTab(destination) },
                        icon = { Icon(destination.icon, contentDescription = null) },
                        label = { Text(destination.label) }
                    )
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
private fun NavHostController.navigateToTab(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
