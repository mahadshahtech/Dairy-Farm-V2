package com.dairyfarm.app.ui.expenses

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
fun ExpenseNavHost(
    modifier: Modifier = Modifier,
    startDestination: String = "exp_hub",
    /** When nested stack is empty (e.g. quick-add overlay), invoke to leave shell route. */
    onExit: (() -> Unit)? = null,
    onOpenReports: (() -> Unit)? = null,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val atRoot = entry?.destination?.route == startDestination

    fun goBack() {
        if (!nav.popBackStack()) {
            onExit?.invoke()
        }
    }

    // At tab hub with no onExit: do not consume system Back (allow activity default).
    // On Categories/list/forms, or quick-add overlay: intercept.
    BackHandler(enabled = !atRoot || onExit != null) {
        goBack()
    }

    NavHost(navController = nav, startDestination = startDestination, modifier = modifier) {
        composable("exp_hub") {
            ExpensesHubScreen(
                onList = { nav.navigate("exp_list") },
                onCategories = { nav.navigate("exp_categories") },
                onMonthly = { nav.navigate("exp_monthly") },
                onAddExpense = { nav.navigate("exp_form") },
                onOpenReports = onOpenReports,
            )
        }
        composable("exp_list") {
            ExpensesListScreen(
                onBack = ::goBack,
                onAdd = { nav.navigate("exp_form") },
                onOpen = { id -> nav.navigate("exp_detail/$id") },
            )
        }
        composable("exp_form") {
            ExpenseFormScreen(
                expenseId = null,
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            "exp_form/{expenseId}",
            arguments = listOf(navArgument("expenseId") { type = NavType.StringType }),
        ) { entry ->
            ExpenseFormScreen(
                expenseId = entry.arguments?.getString("expenseId"),
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            "exp_detail/{expenseId}",
            arguments = listOf(navArgument("expenseId") { type = NavType.StringType }),
        ) { entry ->
            val id = entry.arguments?.getString("expenseId")!!
            ExpenseDetailScreen(
                expenseId = id,
                onBack = ::goBack,
                onEdit = { nav.navigate("exp_form/$id") },
            )
        }
        composable("exp_categories") {
            CategoriesScreen(onBack = ::goBack)
        }
        composable("exp_monthly") {
            MonthlyExpensesScreen(onBack = ::goBack, onOpenReports = onOpenReports)
        }
    }
}
