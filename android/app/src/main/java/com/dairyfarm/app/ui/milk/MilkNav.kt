package com.dairyfarm.app.ui.milk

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

private object MilkRoutes {
    const val Hub = "milk_hub"
    const val Customers = "milk_customers"
    const val CustomerNew = "milk_customer_new"
    const val CustomerEdit = "milk_customer_edit/{customerId}"
    const val CustomerDetail = "milk_customer_detail/{customerId}"
    const val Sales = "milk_sales"
    const val SaleNew = "milk_sale_new?customerId={customerId}"
    const val SaleEdit = "milk_sale_edit/{saleId}"
    const val Monthly = "milk_monthly"
    const val PaymentNew = "milk_payment_new/{customerId}"
}

@Composable
fun MilkNavHost(
    modifier: Modifier = Modifier,
    startDestination: String = MilkRoutes.Hub,
    onExit: (() -> Unit)? = null,
    onOpenReports: (() -> Unit)? = null,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val atRoot = entry?.destination?.route == startDestination ||
        (startDestination.startsWith("milk_sale_new") &&
            entry?.destination?.route?.startsWith("milk_sale_new") == true) ||
        (startDestination == MilkRoutes.Customers &&
            entry?.destination?.route == MilkRoutes.Customers)

    fun goBack() {
        if (!nav.popBackStack()) {
            onExit?.invoke()
        }
    }

    BackHandler(enabled = !atRoot || onExit != null) {
        goBack()
    }

    NavHost(
        navController = nav,
        startDestination = startDestination,
        modifier = modifier,
    ) {
        composable(MilkRoutes.Hub) {
            MilkHubScreen(
                onCustomers = { nav.navigate(MilkRoutes.Customers) },
                onSales = { nav.navigate(MilkRoutes.Sales) },
                onMonthly = { nav.navigate(MilkRoutes.Monthly) },
                onRecordSale = { nav.navigate("milk_sale_new?customerId=") },
                onOpenReports = onOpenReports,
            )
        }
        composable(MilkRoutes.Customers) {
            CustomersListScreen(
                onBack = ::goBack,
                onAdd = { nav.navigate(MilkRoutes.CustomerNew) },
                onOpen = { id -> nav.navigate("milk_customer_detail/$id") },
            )
        }
        composable(MilkRoutes.CustomerNew) {
            CustomerFormScreen(
                customerId = null,
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            MilkRoutes.CustomerEdit,
            arguments = listOf(navArgument("customerId") { type = NavType.StringType }),
        ) { entry ->
            val id = entry.arguments?.getString("customerId")
            CustomerFormScreen(
                customerId = id,
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            MilkRoutes.CustomerDetail,
            arguments = listOf(navArgument("customerId") { type = NavType.StringType }),
        ) { entry ->
            val id = entry.arguments?.getString("customerId")!!
            CustomerDetailScreen(
                customerId = id,
                onBack = ::goBack,
                onEdit = { nav.navigate("milk_customer_edit/$id") },
                onAddSale = { nav.navigate("milk_sale_new?customerId=$id") },
                onAddPayment = { nav.navigate("milk_payment_new/$id") },
            )
        }
        composable(MilkRoutes.Sales) {
            MilkSalesListScreen(
                onBack = ::goBack,
                onAdd = { nav.navigate("milk_sale_new?customerId=") },
                onEdit = { id -> nav.navigate("milk_sale_edit/$id") },
            )
        }
        composable(
            MilkRoutes.SaleNew,
            arguments = listOf(
                navArgument("customerId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val preset = entry.arguments?.getString("customerId")?.ifBlank { null }
            MilkSaleFormScreen(
                saleId = null,
                presetCustomerId = preset,
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(
            MilkRoutes.SaleEdit,
            arguments = listOf(navArgument("saleId") { type = NavType.StringType }),
        ) { entry ->
            MilkSaleFormScreen(
                saleId = entry.arguments?.getString("saleId"),
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
        composable(MilkRoutes.Monthly) {
            MonthlySalesScreen(onBack = ::goBack, onOpenReports = onOpenReports)
        }
        composable(
            MilkRoutes.PaymentNew,
            arguments = listOf(navArgument("customerId") { type = NavType.StringType }),
        ) { entry ->
            PaymentFormScreen(
                customerId = entry.arguments?.getString("customerId")!!,
                onBack = ::goBack,
                onSaved = ::goBack,
            )
        }
    }
}
