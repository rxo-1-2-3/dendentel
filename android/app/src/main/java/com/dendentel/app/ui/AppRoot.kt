package com.dendentel.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.History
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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dendentel.app.di.AppContainer
import com.dendentel.app.ui.contacts.ContactDetailScreen
import com.dendentel.app.ui.contacts.ContactEditScreen
import com.dendentel.app.ui.contacts.ContactsScreen
import com.dendentel.app.ui.groups.GroupsScreen
import com.dendentel.app.ui.history.HistoryScreen
import com.dendentel.app.ui.home.HomeScreen
import com.dendentel.app.ui.nav.Routes
import com.dendentel.app.ui.permissions.PermissionsScreen
import com.dendentel.app.ui.presets.PresetsScreen
import com.dendentel.app.ui.settings.SettingsScreen
import com.dendentel.app.ui.stats.StatsScreen
import com.dendentel.app.ui.templates.TemplatesScreen

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

@Composable
fun AppRoot(container: AppContainer) {
    val navController = rememberNavController()
    val bottomItems = listOf(
        BottomItem(Routes.HOME, "ホーム", Icons.Filled.Home),
        BottomItem(Routes.CONTACTS, "電話帳", Icons.Filled.Contacts),
        BottomItem(Routes.HISTORY, "履歴", Icons.Filled.History),
        BottomItem(Routes.SETTINGS, "設定", Icons.Filled.Settings),
    )

    Scaffold(
        bottomBar = {
            val backStack by navController.currentBackStackEntryAsState()
            val current = backStack?.destination?.route
            NavigationBar {
                bottomItems.forEach { item ->
                    NavigationBarItem(
                        selected = current == item.route,
                        onClick = {
                            navController.navigate(item.route) {
                                popUpTo(Routes.HOME)
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.HOME) { HomeScreen(container, navController) }
            composable(Routes.CONTACTS) { ContactsScreen(container, navController) }
            composable(
                Routes.CONTACT_DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                ContactDetailScreen(container, navController, entry.arguments?.getLong("id") ?: 0L)
            }
            composable(
                Routes.CONTACT_EDIT,
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                ContactEditScreen(container, navController, entry.arguments?.getLong("id") ?: 0L)
            }
            composable(Routes.GROUPS) { GroupsScreen(container, navController) }
            composable(Routes.HISTORY) { HistoryScreen(container, navController) }
            composable(Routes.TEMPLATES) { TemplatesScreen(container, navController) }
            composable(Routes.PRESETS) { PresetsScreen(container, navController) }
            composable(Routes.STATS) { StatsScreen(container, navController) }
            composable(Routes.PERMISSIONS) { PermissionsScreen(navController) }
            composable(Routes.SETTINGS) { SettingsScreen(container, navController) }
        }
    }
}
