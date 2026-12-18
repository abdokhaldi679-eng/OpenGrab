package app.opengrab.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.opengrab.ui.screens.DownloadsScreen
import app.opengrab.ui.screens.FormatScreen
import app.opengrab.ui.screens.HomeScreen
import app.opengrab.ui.screens.PlayerScreen
import app.opengrab.ui.screens.SettingsScreen
import app.opengrab.ui.screens.StatusScreen

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

@Composable
fun AppRoot(vm: MainViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val tabs = listOf(
        TabItem("home", "Accueil", AppIcons.Home),
        TabItem("downloads", "Téléchargements", AppIcons.Download),
        TabItem("status", "Statuts", AppIcons.Photo),
        TabItem("settings", "Réglages", AppIcons.Settings),
    )
    val showBottomBar = tabs.any { it.route == currentRoute }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(padding),
        ) {
            composable("home") {
                HomeScreen(vm = vm, onOpenFormat = { navController.navigate("format") })
            }
            composable("downloads") {
                DownloadsScreen(vm = vm, onPlay = { navController.navigate("player") })
            }
            composable("status") {
                StatusScreen()
            }
            composable("settings") {
                SettingsScreen(vm = vm)
            }
            composable("format") {
                FormatScreen(
                    vm = vm,
                    onBack = { navController.popBackStack() },
                    onDone = {
                        navController.navigate("downloads") {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable("player") {
                PlayerScreen(vm = vm, onBack = { navController.popBackStack() })
            }
        }
    }
}
