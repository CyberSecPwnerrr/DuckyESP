package com.duckyesp.app.ui.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.duckyesp.app.R
import com.duckyesp.app.ui.device.DeviceScreen
import com.duckyesp.app.ui.editor.EditorScreen
import com.duckyesp.app.ui.home.HomeScreen
import com.duckyesp.app.ui.library.LibraryScreen
import com.duckyesp.app.ui.scripts.ScriptsScreen
import com.duckyesp.app.ui.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val SCRIPTS = "scripts"
    const val DEVICE = "device"
    const val SETTINGS = "settings"
    const val LIBRARY = "library"
    const val EDITOR_ARG = "scriptId"
    const val EDITOR = "editor/{$EDITOR_ARG}"

    fun editor(id: Long) = "editor/$id"
}

private data class Tab(val route: String, val labelRes: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.nav_home, Icons.Filled.Home),
    Tab(Routes.SCRIPTS, R.string.nav_scripts, Icons.Filled.Code),
    Tab(Routes.DEVICE, R.string.nav_device, Icons.Filled.Bluetooth),
    Tab(Routes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings)
)

private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun AppNav() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val showBar = tabs.any { tab -> destination?.hierarchy?.any { it.route == tab.route } == true }

    Scaffold(
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = destination?.hierarchy?.any { it.route == tab.route } == true,
                            onClick = { navController.navigateTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.labelRes)) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding)
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenDevice = { navController.navigateTab(Routes.DEVICE) },
                    onOpenScripts = { navController.navigateTab(Routes.SCRIPTS) },
                    onEditScript = { navController.navigate(Routes.editor(it)) }
                )
            }
            composable(Routes.SCRIPTS) {
                ScriptsScreen(
                    onOpenEditor = { navController.navigate(Routes.editor(it)) },
                    onOpenLibrary = { navController.navigate(Routes.LIBRARY) }
                )
            }
            composable(Routes.LIBRARY) {
                LibraryScreen(
                    onBack = { navController.popBackStack() },
                    onOpenEditor = { navController.navigate(Routes.editor(it)) }
                )
            }
            composable(Routes.DEVICE) { DeviceScreen() }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(
                Routes.EDITOR,
                arguments = listOf(navArgument(Routes.EDITOR_ARG) { type = NavType.LongType })
            ) { entry ->
                EditorScreen(
                    scriptId = entry.arguments?.getLong(Routes.EDITOR_ARG) ?: 0L,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
