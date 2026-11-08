package com.dairyfarm.app.ui.care

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun CareNavHost(
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    startDestination: String = "care_hub",
    cattleId: String? = null,
) {
    val nav = rememberNavController()
    val hubStart = when {
        startDestination == "care_health" && cattleId != null -> "care_health/$cattleId"
        startDestination == "care_breeding" && cattleId != null -> "care_breeding/$cattleId"
        else -> startDestination
    }
    NavHost(navController = nav, startDestination = hubStart, modifier = modifier) {
        composable("care_hub") {
            CareHubScreen(
                onBack = onExit,
                onFeed = { nav.navigate("care_feed") },
                onHealth = { nav.navigate("care_health") },
                onBreeding = { nav.navigate("care_breeding") },
                onAlerts = { nav.navigate("care_alerts") },
                onPrefs = { nav.navigate("care_prefs") },
                onStockActivity = { nav.navigate("care_stock_activity") },
            )
        }
        composable("care_stock_activity") {
            CareActivityFormScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
        composable("care_feed") {
            FeedManagementScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
        composable("care_health") {
            HealthHistoryScreen(
                onBack = { if (!nav.popBackStack()) onExit() },
                cattleIdFilter = null,
            )
        }
        composable(
            "care_health/{cattleId}",
            arguments = listOf(navArgument("cattleId") { type = NavType.StringType }),
        ) { entry ->
            HealthHistoryScreen(
                onBack = { if (!nav.popBackStack()) onExit() },
                cattleIdFilter = entry.arguments?.getString("cattleId"),
            )
        }
        composable("care_breeding") {
            BreedingTimelineScreen(
                onBack = { if (!nav.popBackStack()) onExit() },
                cattleIdFilter = null,
            )
        }
        composable(
            "care_breeding/{cattleId}",
            arguments = listOf(navArgument("cattleId") { type = NavType.StringType }),
        ) { entry ->
            BreedingTimelineScreen(
                onBack = { if (!nav.popBackStack()) onExit() },
                cattleIdFilter = entry.arguments?.getString("cattleId"),
            )
        }
        composable("care_alerts") {
            AlertsCenterScreen(
                onBack = { if (!nav.popBackStack()) onExit() },
                onPrefs = { nav.navigate("care_prefs") },
            )
        }
        composable("care_prefs") {
            AlertPreferencesScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
    }
}
