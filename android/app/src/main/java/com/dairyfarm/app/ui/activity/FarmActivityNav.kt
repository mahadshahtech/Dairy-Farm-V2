package com.dairyfarm.app.ui.activity

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun FarmActivityNavHost(
    modifier: Modifier = Modifier,
    startDestination: String = "farm_activity",
    onExit: () -> Unit,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val atRoot = route == "farm_activity" || route?.startsWith("cattle_timeline") == true

    fun goBack() {
        if (!nav.popBackStack()) onExit()
    }

    BackHandler { goBack() }

    NavHost(navController = nav, startDestination = startDestination, modifier = modifier) {
        composable("farm_activity") {
            FarmActivityScreen(onBack = ::goBack)
        }
        composable(
            "cattle_timeline/{cattleId}?title={title}",
            arguments = listOf(
                navArgument("cattleId") { type = NavType.StringType },
                navArgument("title") {
                    type = NavType.StringType
                    defaultValue = ""
                    nullable = true
                },
            ),
        ) { backStack ->
            FarmActivityScreen(
                onBack = ::goBack,
                cattleId = backStack.arguments?.getString("cattleId"),
                cattleTitle = backStack.arguments?.getString("title")?.ifBlank { null },
            )
        }
    }
}
