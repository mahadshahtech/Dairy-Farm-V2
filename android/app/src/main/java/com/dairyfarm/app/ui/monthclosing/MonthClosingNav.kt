package com.dairyfarm.app.ui.monthclosing

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun MonthClosingNavHost(
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "mc_overview", modifier = modifier) {
        composable("mc_overview") {
            MonthClosingOverviewScreen(
                onBack = onExit,
                onMonth = { ym -> nav.navigate("mc_month/$ym") },
                onPreferences = { nav.navigate("mc_prefs") },
            )
        }
        composable(
            "mc_month/{yearMonth}",
            arguments = listOf(navArgument("yearMonth") { type = NavType.StringType }),
        ) { entry ->
            val ym = entry.arguments?.getString("yearMonth")!!
            MonthDetailScreen(
                yearMonth = ym,
                onBack = { if (!nav.popBackStack()) onExit() },
                onPreview = { nav.navigate("mc_preview/$ym") },
                onSnapshots = { nav.navigate("mc_snapshots/$ym") },
            )
        }
        composable(
            "mc_preview/{yearMonth}",
            arguments = listOf(navArgument("yearMonth") { type = NavType.StringType }),
        ) { entry ->
            val ym = entry.arguments?.getString("yearMonth")!!
            ClosePreviewScreen(
                yearMonth = ym,
                onBack = { if (!nav.popBackStack()) onExit() },
                onClosed = {
                    nav.popBackStack("mc_overview", inclusive = false)
                    nav.navigate("mc_month/$ym")
                },
            )
        }
        composable(
            "mc_snapshots/{yearMonth}",
            arguments = listOf(navArgument("yearMonth") { type = NavType.StringType }),
        ) { entry ->
            val ym = entry.arguments?.getString("yearMonth")!!
            SnapshotHistoryScreen(
                yearMonth = ym,
                onBack = { if (!nav.popBackStack()) onExit() },
            )
        }
        composable("mc_prefs") {
            ClosingPreferencesScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
    }
}
