package com.dairyfarm.app.ui.finance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

@Composable
fun FinanceNavHost(
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "fin_hub", modifier = modifier) {
        composable("fin_hub") {
            FinanceHubScreen(
                onBack = onExit,
                onDaily = { nav.navigate("fin_daily") },
                onOverview = { nav.navigate("fin_overview") },
                onPnl = { nav.navigate("fin_pnl") },
                onBreakdown = { nav.navigate("fin_breakdown") },
                onTrends = { nav.navigate("fin_trends") },
                onPeriod = { nav.navigate("fin_period") },
            )
        }
        composable("fin_daily") { entry ->
            val parent = remember(entry) { nav.getBackStackEntry("fin_hub") }
            FinanceDailyScreen(
                onBack = { nav.popBackStack() },
                vm = hiltViewModel(parent),
            )
        }
        composable("fin_overview") { entry ->
            val parent = remember(entry) { nav.getBackStackEntry("fin_hub") }
            FinanceOverviewScreen(
                onBack = { nav.popBackStack() },
                vm = hiltViewModel(parent),
            )
        }
        composable("fin_pnl") { entry ->
            val parent = remember(entry) { nav.getBackStackEntry("fin_hub") }
            FinancePnlScreen(
                onBack = { nav.popBackStack() },
                vm = hiltViewModel(parent),
            )
        }
        composable("fin_breakdown") { entry ->
            val parent = remember(entry) { nav.getBackStackEntry("fin_hub") }
            FinanceBreakdownScreen(
                onBack = { nav.popBackStack() },
                vm = hiltViewModel(parent),
            )
        }
        composable("fin_trends") { entry ->
            val parent = remember(entry) { nav.getBackStackEntry("fin_hub") }
            FinanceTrendsScreen(
                onBack = { nav.popBackStack() },
                vm = hiltViewModel(parent),
            )
        }
        composable("fin_period") { entry ->
            val parent = remember(entry) { nav.getBackStackEntry("fin_hub") }
            FinancePeriodScreen(
                onBack = { nav.popBackStack() },
                vm = hiltViewModel(parent),
            )
        }
    }
}
