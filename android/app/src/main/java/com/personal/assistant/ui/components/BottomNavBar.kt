package com.personal.assistant.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.personal.assistant.ui.navigation.ScreenRoutes
import com.personal.assistant.ui.theme.*

data class BottomNavItem(
    val title: String,
    val route: String,
    val icon: ImageVector
)

@Composable
fun BottomNavBar(navController: NavController) {
    val items = listOf(
        BottomNavItem("HOME", ScreenRoutes.Home.route, Icons.Default.Home),
        BottomNavItem("TASKS", ScreenRoutes.Tasks.route, Icons.Default.Checklist),
        BottomNavItem("MEMORY", ScreenRoutes.Memory.route, Icons.Default.Memory),
        BottomNavItem("ACTIVITY", ScreenRoutes.Activity.route, Icons.Default.History),
        BottomNavItem("SETTINGS", ScreenRoutes.Settings.route, Icons.Default.Settings)
    )

    val navBackStackEntry = navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry.value?.destination?.route

    NavigationBar(
        containerColor = HudBackground,
        contentColor = TextPrimary,
        modifier = Modifier.drawBehind {
            drawLine(
                color = CyanDim,
                start = Offset(0f, 0f),
                end = Offset(size.width, 0f),
                strokeWidth = 1.dp.toPx()
            )
        }
    ) {
        items.forEach { item ->
            val selected = currentRoute == item.route
            NavigationBarItem(
                icon = { Icon(item.icon, contentDescription = item.title, tint = if (selected) CyanPrimary else TextMuted) },
                label = { Text(item.title) },
                selected = selected,
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = CyanSubtle
                ),
                onClick = {
                    if (currentRoute != item.route) {
                        navController.navigate(item.route) {
                            popUpTo(ScreenRoutes.Home.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }
            )
        }
    }
}
