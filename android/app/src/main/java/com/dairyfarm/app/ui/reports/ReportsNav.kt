package com.dairyfarm.app.ui.reports

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun ReportsNavHost(
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    startSaleId: String? = null,
) {
    val nav = rememberNavController()
    val start = if (startSaleId != null) "invoice/$startSaleId" else "reports_hub"
    NavHost(navController = nav, startDestination = start, modifier = modifier) {
        composable("reports_hub") {
            ReportsHubScreen(
                onBack = onExit,
                onExcel = { nav.navigate("reports_excel") },
                onPdf = { nav.navigate("reports_pdf") },
                onStatements = { nav.navigate("reports_statements") },
                onHistory = { nav.navigate("reports_history") },
            )
        }
        composable("reports_excel") {
            ExcelExportScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
        composable("reports_pdf") {
            PdfExportScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
        composable("reports_statements") {
            CustomerStatementScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
        composable("reports_history") {
            ExportHistoryScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
        composable(
            "invoice/{saleId}",
            arguments = listOf(navArgument("saleId") { type = NavType.StringType }),
        ) { entry ->
            InvoiceFromSaleScreen(
                milkSaleId = entry.arguments?.getString("saleId")!!,
                onBack = { if (!nav.popBackStack()) onExit() },
            )
        }
    }
}
