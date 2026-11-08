package com.dairyfarm.app.ui.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import com.dairyfarm.app.R
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.CompactStatCard
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmTheme
import com.dairyfarm.core.designsystem.FarmHeader
import com.dairyfarm.core.designsystem.FinancialSummaryCard
import com.dairyfarm.core.designsystem.OutstandingBalancesRow
import com.dairyfarm.core.designsystem.PremiumBottomNav
import com.dairyfarm.core.designsystem.PremiumHeroCard
import com.dairyfarm.core.designsystem.PremiumNavItem
import com.dairyfarm.core.designsystem.QuickActionTile
import com.dairyfarm.core.designsystem.ThemeMode

@Preview(name = "Premium Dashboard + hero art", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
fun PreviewPremiumDashboard() {
    DairyFarmTheme(themeMode = ThemeMode.Light) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
            ) {
                FarmHeader(
                    farmName = "Sample Farm",
                    location = "Punjab",
                    alertCount = 2,
                    onAlertsClick = {},
                )
                PremiumHeroCard(painter = painterResource(R.drawable.dairy_farm_hero))
                Text("Good day, Operator!", style = MaterialTheme.typography.headlineMedium)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
                ) {
                    CompactMetricCard("Milk produced", DisplayFormat.volumeLitres("12.500"), DairyFarmIconKind.Milk, Modifier.weight(1f))
                    CompactMetricCard("Litres sold", DisplayFormat.volumeLitres("10.000"), DairyFarmIconKind.Sale, Modifier.weight(1f))
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
                ) {
                    CompactMetricCard(
                        "Revenue",
                        DisplayFormat.moneyRs("5000"),
                        DairyFarmIconKind.Revenue,
                        Modifier.weight(1f),
                        valueColor = DairyFarmColors.RevenueGreen,
                    )
                    CompactMetricCard(
                        "Expenses",
                        DisplayFormat.moneyRs("1200"),
                        DairyFarmIconKind.Expense,
                        Modifier.weight(1f),
                        valueColor = DairyFarmColors.ExpenseCoral,
                    )
                }
                FinancialSummaryCard(
                    title = "This month profit",
                    amount = DisplayFormat.moneyRs("18400"),
                    chartValues = listOf(120f, 80f, 200f, 150f, 90f, 220f, 180f),
                )
                OutstandingBalancesRow(label = "Outstanding balances", amount = DisplayFormat.moneyRs("3200"), onClick = {})
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
                ) {
                    CompactStatCard("Active cattle", "14", Modifier.weight(1f))
                    CompactStatCard(
                        "Open alerts",
                        "2",
                        Modifier.weight(1f),
                        valueColor = DairyFarmColors.ExpenseCoral,
                    )
                }
                DairyFarmSectionLabel("Quick actions")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    QuickActionTile("Add Milk", DairyFarmIconKind.AddMilk, {}, Modifier.weight(1f))
                    QuickActionTile("New Sale", DairyFarmIconKind.AddSale, {}, Modifier.weight(1f))
                    QuickActionTile("Add Expense", DairyFarmIconKind.AddExpense, {}, Modifier.weight(1f))
                    QuickActionTile("Add Cattle", DairyFarmIconKind.AddCattle, {}, Modifier.weight(1f))
                }
            }
        }
    }
}

@Preview(name = "Premium bottom nav", showBackground = true, widthDp = 360, heightDp = 80)
@Composable
fun PreviewPremiumBottomNav() {
    DairyFarmTheme(themeMode = ThemeMode.Light) {
        PremiumBottomNav(
            items = listOf(
                PremiumNavItem("milk", "Milk", com.dairyfarm.core.designsystem.DairyFarmNavIcons.Milk),
                PremiumNavItem("expenses", "Expenses", com.dairyfarm.core.designsystem.DairyFarmNavIcons.Expenses),
                PremiumNavItem("home", "Home", com.dairyfarm.core.designsystem.DairyFarmNavIcons.Home),
                PremiumNavItem("cattle", "Cattle", com.dairyfarm.core.designsystem.DairyFarmNavIcons.Cattle),
                PremiumNavItem("more", "More", com.dairyfarm.core.designsystem.DairyFarmNavIcons.More),
            ),
            selectedKey = "home",
            onSelect = {},
        )
    }
}
