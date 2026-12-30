package com.remote360.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.remote360.app.ui.Remote360ViewModel
import com.remote360.app.ui.screens.AutomationScreen
import com.remote360.app.ui.screens.DeviceDetailsScreen
import com.remote360.app.ui.screens.DevicesScreen
import com.remote360.app.ui.screens.DiscoveryScreen
import com.remote360.app.ui.screens.HomeScreen
import com.remote360.app.ui.screens.PairingScreen
import com.remote360.app.ui.screens.RemoteScreen
import com.remote360.app.ui.screens.SettingsScreen
import com.remote360.app.ui.screens.SmartHomeScreen
import com.remote360.app.ui.theme.Remote360Colors
import com.remote360.app.ui.theme.UniversalRemote360Theme
import dagger.hilt.android.AndroidEntryPoint

sealed class AppRoute(val route: String, val label: String, val icon: ImageVector? = null) {
    data object Home : AppRoute("home", "Home", Icons.Rounded.Home)
    data object Devices : AppRoute("devices", "Devices", Icons.Rounded.Devices)
    data object Remote : AppRoute("remote", "Remote", Icons.Rounded.SettingsRemote)
    data object Automation : AppRoute("automation", "Automation", Icons.Rounded.Bolt)
    data object Settings : AppRoute("settings", "Settings", Icons.Rounded.Settings)
    data object Discovery : AppRoute("discovery", "Discover")
    data object SmartHome : AppRoute("smarthome", "Smart Home")
    data object Pairing : AppRoute("pairing/{deviceId}", "Pair") {
        fun create(deviceId: String) = "pairing/$deviceId"
    }
    data object Details : AppRoute("details/{deviceId}", "Details") {
        fun create(deviceId: String) = "details/$deviceId"
    }
}

private val bottomNavItems = listOf(
    AppRoute.Home,
    AppRoute.Devices,
    AppRoute.Remote,
    AppRoute.Automation,
    AppRoute.Settings
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: Remote360ViewModel = hiltViewModel()
            val settings by viewModel.settings.collectAsState()
            UniversalRemote360Theme(themeMode = settings.themeMode) {
                Remote360AppShell(viewModel)
            }
        }
    }
}

@Composable
fun Remote360AppShell(viewModel: Remote360ViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val devices by viewModel.devices.collectAsState()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = bottomNavItems.any { it.route == currentRoute }

    LaunchedEffect(Unit) {
        viewModel.toasts.collect { toast ->
            snackbarHostState.showSnackbar(toast.message)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    bottomNavItems.forEach { item ->
                        val selected = currentRoute == item.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon!!, contentDescription = item.label) },
                            label = { Text(item.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = Remote360Colors.OrangeAccent.copy(alpha = 0.16f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppRoute.Home.route,
            modifier = Modifier.padding(innerPadding),
            enterTransition = { fadeIn() },
            exitTransition = { fadeOut() }
        ) {
            composable(AppRoute.Home.route) {
                HomeScreen(
                    viewModel = viewModel,
                    onOpenDiscovery = { navController.navigate(AppRoute.Discovery.route) },
                    onOpenRemote = { dev ->
                        viewModel.selectDevice(dev.id)
                        navController.navigate(AppRoute.Remote.route)
                    },
                    onOpenDetails = { dev -> navController.navigate(AppRoute.Details.create(dev.id)) },
                    onOpenSmartHome = { navController.navigate(AppRoute.SmartHome.route) },
                    onOpenDevices = { navController.navigate(AppRoute.Devices.route) }
                )
            }
            composable(AppRoute.Devices.route) {
                DevicesScreen(
                    viewModel = viewModel,
                    onOpenDiscovery = { navController.navigate(AppRoute.Discovery.route) },
                    onOpenRemote = { dev ->
                        viewModel.selectDevice(dev.id)
                        navController.navigate(AppRoute.Remote.route)
                    },
                    onOpenDetails = { dev -> navController.navigate(AppRoute.Details.create(dev.id)) }
                )
            }
            composable(AppRoute.Remote.route) {
                RemoteScreen(
                    viewModel = viewModel,
                    onOpenDiscovery = { navController.navigate(AppRoute.Discovery.route) },
                    onOpenPair = { dev ->
                        viewModel.clearPairingResult()
                        navController.navigate(AppRoute.Pairing.create(dev.id))
                    },
                    onOpenSmartHome = { navController.navigate(AppRoute.SmartHome.route) }
                )
            }
            composable(AppRoute.Automation.route) {
                AutomationScreen(viewModel = viewModel)
            }
            composable(AppRoute.Settings.route) {
                SettingsScreen(viewModel = viewModel)
            }
            composable(AppRoute.Discovery.route) {
                DiscoveryScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onPairDevice = { dev ->
                        viewModel.clearPairingResult()
                        navController.navigate(AppRoute.Pairing.create(dev.id))
                    }
                )
            }
            composable(AppRoute.SmartHome.route) {
                SmartHomeScreen(
                    viewModel = viewModel,
                    onOpenPair = { dev ->
                        viewModel.clearPairingResult()
                        navController.navigate(AppRoute.Pairing.create(dev.id))
                    }
                )
            }
            composable(
                AppRoute.Pairing.route,
                arguments = listOf(navArgument("deviceId") { type = NavType.StringType })
            ) { entry ->
                val devId = entry.arguments?.getString("deviceId")
                val dev = devices.firstOrNull { it.id == devId }
                if (dev != null) {
                    PairingScreen(
                        device = dev,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onPairedOpenRemote = {
                            viewModel.selectDevice(dev.id)
                            navController.navigate(AppRoute.Remote.route) {
                                popUpTo(AppRoute.Home.route)
                            }
                        }
                    )
                }
            }
            composable(
                AppRoute.Details.route,
                arguments = listOf(navArgument("deviceId") { type = NavType.StringType })
            ) { entry ->
                val devId = entry.arguments?.getString("deviceId")
                val dev = devices.firstOrNull { it.id == devId }
                if (dev != null) {
                    DeviceDetailsScreen(
                        device = dev,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenPair = {
                            viewModel.clearPairingResult()
                            navController.navigate(AppRoute.Pairing.create(dev.id))
                        },
                        onOpenRemote = {
                            viewModel.selectDevice(dev.id)
                            navController.navigate(AppRoute.Remote.route)
                        }
                    )
                }
            }
        }
    }
}
