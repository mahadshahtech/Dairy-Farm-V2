package com.dairyfarm.app.ui.cattle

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
import com.dairyfarm.app.ui.activity.FarmActivityScreen
import com.dairyfarm.app.ui.care.BreedingTimelineScreen
import com.dairyfarm.app.ui.care.HealthHistoryScreen

@Composable
fun CattleNavHost(
    modifier: Modifier = Modifier,
    startDestination: String = "cattle_hub",
    onExit: (() -> Unit)? = null,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val atRoot = route == startDestination

    fun goBack() {
        if (!nav.popBackStack()) {
            onExit?.invoke()
        }
    }

    BackHandler(enabled = !atRoot || onExit != null) {
        goBack()
    }

    NavHost(navController = nav, startDestination = startDestination, modifier = modifier) {
        composable("cattle_hub") {
            CattleHubScreen(
                onList = { nav.navigate("cattle_list") },
                onDaily = { nav.navigate("cattle_daily") },
                onAnalytics = { nav.navigate("cattle_analytics") },
                onVsSales = { nav.navigate("cattle_vs_sales") },
            )
        }
        composable("cattle_list") {
            CattleListScreen(
                onBack = ::goBack,
                onAdd = { nav.navigate("cattle_form") },
                onOpen = { id -> nav.navigate("cattle_profile/$id") },
            )
        }
        composable("cattle_form") {
            CattleFormScreen(
                cattleId = null,
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            "cattle_form/{cattleId}",
            arguments = listOf(navArgument("cattleId") { type = NavType.StringType }),
        ) { entry ->
            CattleFormScreen(
                cattleId = entry.arguments?.getString("cattleId"),
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            "cattle_profile/{cattleId}",
            arguments = listOf(navArgument("cattleId") { type = NavType.StringType }),
        ) { entry ->
            val id = entry.arguments?.getString("cattleId")!!
            CattleProfileScreen(
                cattleId = id,
                onBack = ::goBack,
                onEdit = { nav.navigate("cattle_form/$id") },
                onHistory = { nav.navigate("cattle_history/$id") },
                onAddProduction = { nav.navigate("prod_form?cattleId=$id") },
                onHealth = { nav.navigate("cattle_health/$id") },
                onBreeding = { nav.navigate("cattle_breeding/$id") },
                onActivityTimeline = { nav.navigate("cattle_activity/$id") },
            )
        }
        composable(
            "cattle_activity/{cattleId}",
            arguments = listOf(navArgument("cattleId") { type = NavType.StringType }),
        ) { entry ->
            FarmActivityScreen(
                cattleId = entry.arguments?.getString("cattleId"),
                onBack = ::goBack,
            )
        }
        composable(
            "cattle_health/{cattleId}",
            arguments = listOf(navArgument("cattleId") { type = NavType.StringType }),
        ) { entry ->
            HealthHistoryScreen(
                cattleIdFilter = entry.arguments?.getString("cattleId"),
                onBack = ::goBack,
            )
        }
        composable(
            "cattle_breeding/{cattleId}",
            arguments = listOf(navArgument("cattleId") { type = NavType.StringType }),
        ) { entry ->
            BreedingTimelineScreen(
                cattleIdFilter = entry.arguments?.getString("cattleId"),
                onBack = ::goBack,
            )
        }
        composable(
            "cattle_history/{cattleId}",
            arguments = listOf(navArgument("cattleId") { type = NavType.StringType }),
        ) { entry ->
            CattleProductionHistoryScreen(
                cattleId = entry.arguments?.getString("cattleId")!!,
                onBack = ::goBack,
            )
        }
        composable("cattle_daily") {
            DailyProductionScreen(
                onBack = ::goBack,
                onAdd = { nav.navigate("prod_form?cattleId=") },
            )
        }
        composable(
            "prod_form?cattleId={cattleId}",
            arguments = listOf(
                navArgument("cattleId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            ProductionFormScreen(
                productionId = null,
                presetCattleId = entry.arguments?.getString("cattleId")?.ifBlank { null },
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable("cattle_analytics") {
            ProductionAnalyticsScreen(onBack = ::goBack)
        }
        composable("cattle_vs_sales") {
            ProductionVsSalesScreen(onBack = ::goBack)
        }
    }
}
