package com.dairyfarm.app.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dairyfarm.app.R
import com.dairyfarm.app.data.auth.SessionSnapshot
import com.dairyfarm.app.ui.activity.FarmActivityNavHost
import com.dairyfarm.app.ui.care.CareNavHost
import com.dairyfarm.app.ui.cattle.CattleNavHost
import com.dairyfarm.app.ui.expenses.ExpenseNavHost
import com.dairyfarm.app.ui.finance.FinanceNavHost
import com.dairyfarm.app.ui.home.HomeDashboardScreen
import com.dairyfarm.app.ui.inventory.InventoryNavHost
import com.dairyfarm.app.ui.inventory.InventoryPermissions
import com.dairyfarm.app.ui.milk.MilkNavHost
import com.dairyfarm.app.ui.monthclosing.MonthClosingNavHost
import com.dairyfarm.app.ui.reports.ReportsNavHost
import com.dairyfarm.app.ui.settings.FarmSettingsScreen
import com.dairyfarm.app.ui.sync.SyncStatusScreen
import com.dairyfarm.app.ui.team.TeamNavHost
import com.dairyfarm.core.designsystem.ColorfulIconTile
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.ModuleNavCard
import com.dairyfarm.core.designsystem.PremiumBottomNav
import com.dairyfarm.core.designsystem.PremiumNavItem
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.ThemeMode

private const val ROUTE_SYNC = "sync_status"
private const val ROUTE_FINANCE = "finance_hub"
private const val ROUTE_CARE = "care_hub"
private const val ROUTE_ALERTS = "care_alerts_direct"
private const val ROUTE_REPORTS = "reports_hub"
private const val ROUTE_TEAM = "team_hub"
private const val ROUTE_MONTH_CLOSING = "month_closing_hub"
private const val ROUTE_FARM_SETTINGS = "farm_settings"
private const val ROUTE_QUICK_SALE = "quick_sale"
private const val ROUTE_QUICK_EXPENSE = "quick_expense"
private const val ROUTE_QUICK_PRODUCTION = "quick_production"
private const val ROUTE_QUICK_CUSTOMERS = "quick_customers"
private const val ROUTE_INVENTORY = "inventory_hub"
private const val ROUTE_FARM_ACTIVITY = "farm_activity_hub"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DairyFarmAppShell(
    session: SessionSnapshot,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onLogout: () -> Unit,
) {
    val navController = rememberNavController()
    val destinations = AppDestination.entries
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val hideBottomBar = currentRoute == ROUTE_SYNC ||
        currentRoute == ROUTE_FINANCE ||
        currentRoute == ROUTE_CARE ||
        currentRoute == ROUTE_ALERTS ||
        currentRoute == ROUTE_REPORTS ||
        currentRoute == ROUTE_TEAM ||
        currentRoute == ROUTE_MONTH_CLOSING ||
        currentRoute == ROUTE_FARM_SETTINGS ||
        currentRoute == ROUTE_QUICK_SALE ||
        currentRoute == ROUTE_QUICK_EXPENSE ||
        currentRoute == ROUTE_QUICK_PRODUCTION ||
        currentRoute == ROUTE_QUICK_CUSTOMERS ||
        currentRoute == ROUTE_INVENTORY ||
        currentRoute == ROUTE_FARM_ACTIVITY

    // Home owns its compact header; More shows farm identity. Other tabs use nested bars.
    val showShellTopBar = currentRoute == AppDestination.More.route

    Scaffold(
        topBar = {
            if (showShellTopBar) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = session.farm.name,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = session.user.fullName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        },
        bottomBar = {
            if (!hideBottomBar) {
                val navItems = destinations.map { dest ->
                    PremiumNavItem(
                        key = dest.route,
                        label = stringResource(dest.labelRes),
                        icon = dest.icon,
                    )
                }
                PremiumBottomNav(
                    items = navItems,
                    selectedKey = currentRoute,
                    onSelect = { item ->
                        navController.navigate(item.key) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = AppDestination.Home.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(AppDestination.Home.route) {
                HomeDashboardScreen(
                    session = session,
                    onOpenMilkSales = {
                        navController.navigate(AppDestination.Milk.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenNewSale = { navController.navigate(ROUTE_QUICK_SALE) },
                    onOpenProduction = { navController.navigate(ROUTE_QUICK_PRODUCTION) },
                    onOpenExpenses = { navController.navigate(ROUTE_QUICK_EXPENSE) },
                    onOpenPaymentsHint = { navController.navigate(ROUTE_QUICK_CUSTOMERS) },
                    onOpenCattle = {
                        navController.navigate(AppDestination.Cattle.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenAlerts = { navController.navigate(ROUTE_ALERTS) },
                    onOpenSync = { navController.navigate(ROUTE_SYNC) },
                    onOpenFinance = { navController.navigate(ROUTE_FINANCE) },
                )
            }
            composable(AppDestination.Milk.route) {
                MilkNavHost(
                    onOpenReports = { navController.navigate(ROUTE_REPORTS) },
                )
            }
            composable(AppDestination.Expenses.route) {
                ExpenseNavHost(
                    onOpenReports = { navController.navigate(ROUTE_REPORTS) },
                )
            }
            composable(AppDestination.Cattle.route) {
                CattleNavHost()
            }
            composable(AppDestination.More.route) {
                MoreHubScreen(
                    canViewFinance = session.membership.role == "OWNER" ||
                        session.membership.permissions?.get("financeView") == true,
                    canExportReports = session.membership.role == "OWNER" ||
                        session.membership.permissions?.get("reportsExport") == true,
                    canManageTeam = session.membership.role == "OWNER" ||
                        session.membership.permissions?.get("teamManage") == true,
                    canEditFarmSettings = session.membership.role == "OWNER" ||
                        session.membership.permissions?.get("settingsFarm") == true,
                    canViewInventory = InventoryPermissions.canView(session),
                    isOwner = session.membership.role == "OWNER",
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    onOpenSync = { navController.navigate(ROUTE_SYNC) },
                    onOpenFinance = { navController.navigate(ROUTE_FINANCE) },
                    onOpenCare = { navController.navigate(ROUTE_CARE) },
                    onOpenFarmActivity = { navController.navigate(ROUTE_FARM_ACTIVITY) },
                    onOpenAlerts = { navController.navigate(ROUTE_ALERTS) },
                    onOpenReports = { navController.navigate(ROUTE_REPORTS) },
                    onOpenTeam = { navController.navigate(ROUTE_TEAM) },
                    onOpenMonthClosing = { navController.navigate(ROUTE_MONTH_CLOSING) },
                    onOpenFarmSettings = { navController.navigate(ROUTE_FARM_SETTINGS) },
                    onOpenCustomers = { navController.navigate(ROUTE_QUICK_CUSTOMERS) },
                    onOpenInventory = { navController.navigate(ROUTE_INVENTORY) },
                    onLogout = onLogout,
                )
            }
            composable(ROUTE_INVENTORY) {
                InventoryNavHost(onExit = { navController.popBackStack() })
            }
            composable(ROUTE_FARM_ACTIVITY) {
                FarmActivityNavHost(onExit = { navController.popBackStack() })
            }
            composable(ROUTE_SYNC) {
                SyncStatusScreen(onBack = { navController.popBackStack() })
            }
            composable(ROUTE_FINANCE) {
                FinanceNavHost(onExit = { navController.popBackStack() })
            }
            composable(ROUTE_CARE) {
                CareNavHost(onExit = { navController.popBackStack() })
            }
            composable(ROUTE_ALERTS) {
                CareNavHost(
                    onExit = { navController.popBackStack() },
                    startDestination = "care_alerts",
                )
            }
            composable(ROUTE_REPORTS) {
                ReportsNavHost(onExit = { navController.popBackStack() })
            }
            composable(ROUTE_TEAM) {
                TeamNavHost(onExit = { navController.popBackStack() })
            }
            composable(ROUTE_MONTH_CLOSING) {
                MonthClosingNavHost(onExit = { navController.popBackStack() })
            }
            composable(ROUTE_FARM_SETTINGS) {
                FarmSettingsScreen(onBack = { navController.popBackStack() })
            }
            composable(ROUTE_QUICK_SALE) {
                MilkNavHost(
                    startDestination = "milk_sale_new?customerId=",
                    onExit = { navController.popBackStack() },
                )
            }
            composable(ROUTE_QUICK_CUSTOMERS) {
                MilkNavHost(
                    startDestination = "milk_customers",
                    onExit = { navController.popBackStack() },
                )
            }
            composable(ROUTE_QUICK_EXPENSE) {
                ExpenseNavHost(
                    startDestination = "exp_form",
                    onExit = { navController.popBackStack() },
                )
            }
            composable(ROUTE_QUICK_PRODUCTION) {
                CattleNavHost(
                    startDestination = "cattle_daily",
                    onExit = { navController.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun MoreHubScreen(
    canViewFinance: Boolean,
    canExportReports: Boolean,
    canManageTeam: Boolean,
    canEditFarmSettings: Boolean,
    canViewInventory: Boolean,
    isOwner: Boolean,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOpenSync: () -> Unit,
    onOpenFinance: () -> Unit,
    onOpenCare: () -> Unit,
    onOpenFarmActivity: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenTeam: () -> Unit,
    onOpenMonthClosing: () -> Unit,
    onOpenFarmSettings: () -> Unit,
    onOpenCustomers: () -> Unit,
    onOpenInventory: () -> Unit,
    onLogout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
    ) {
        SectionHeader(
            title = stringResource(R.string.more_hub_title),
            subtitle = stringResource(R.string.more_hub_subtitle),
        )

        DairyFarmSectionLabel("Operations")
        ModuleNavCard(
            title = "Customers",
            subtitle = "Directory, rates, balances",
            iconKind = DairyFarmIconKind.Customers,
            onClick = onOpenCustomers,
        )
        if (canViewInventory) {
            ModuleNavCard(
                title = "Inventory",
                subtitle = "Stock on-hand, receipts, adjustments",
                iconKind = DairyFarmIconKind.Feed,
                onClick = onOpenInventory,
            )
        }
        if (canViewFinance) {
            ModuleNavCard(
                title = "Finance",
                subtitle = "Revenue, P&L, cost per litre, trends",
                iconKind = DairyFarmIconKind.Finance,
                onClick = onOpenFinance,
            )
        }
        if (canExportReports) {
            ModuleNavCard(
                title = "Reports",
                subtitle = "Statements, invoices, Excel & PDF",
                iconKind = DairyFarmIconKind.Reports,
                onClick = onOpenReports,
            )
        }
        if (isOwner || canViewFinance) {
            ModuleNavCard(
                title = "Month Closing",
                subtitle = "Close months, snapshots, reopen",
                iconKind = DairyFarmIconKind.MonthClosing,
                onClick = onOpenMonthClosing,
            )
        }

        DairyFarmSectionLabel("Livestock")
        ModuleNavCard(
            title = "Farm activity",
            subtitle = "Care, stock use, employees, timelines",
            iconKind = DairyFarmIconKind.Reports,
            onClick = onOpenFarmActivity,
        )
        ModuleNavCard(
            title = "Cattle care",
            subtitle = "Feed, veterinary, breeding, calving",
            iconKind = DairyFarmIconKind.Vet,
            onClick = onOpenCare,
        )
        ModuleNavCard(
            title = "Smart alerts",
            subtitle = "Vaccinations, calving, production reminders",
            iconKind = DairyFarmIconKind.Alert,
            onClick = onOpenAlerts,
        )

        DairyFarmSectionLabel("Farm & account")
        if (canManageTeam) {
            ModuleNavCard(
                title = "Team & permissions",
                subtitle = "Members, invites, roles, audit",
                iconKind = DairyFarmIconKind.Team,
                onClick = onOpenTeam,
            )
        }
        ModuleNavCard(
            title = "Data & Sync",
            subtitle = "Pending uploads, conflicts, connectivity",
            iconKind = DairyFarmIconKind.Sync,
            onClick = onOpenSync,
        )
        ModuleNavCard(
            title = stringResource(R.string.settings_farm_title),
            subtitle = if (canEditFarmSettings || isOwner) {
                "Name, contact, timezone, currency"
            } else {
                "View farm profile"
            },
            iconKind = DairyFarmIconKind.Settings,
            onClick = onOpenFarmSettings,
        )

        DairyFarmSectionLabel(stringResource(R.string.more_appearance))
        DairyFarmSurfaceCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
            ) {
                ColorfulIconTile(kind = DairyFarmIconKind.Settings, size = 32.dp)
                Column(Modifier.weight(1f)) {
                    Text("Theme", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "System, light, or dark appearance",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
            ) {
                FilterChip(
                    selected = themeMode == ThemeMode.System,
                    onClick = { onThemeModeChange(ThemeMode.System) },
                    label = { Text(stringResource(R.string.theme_system)) },
                )
                FilterChip(
                    selected = themeMode == ThemeMode.Light,
                    onClick = { onThemeModeChange(ThemeMode.Light) },
                    label = { Text(stringResource(R.string.theme_light)) },
                )
                FilterChip(
                    selected = themeMode == ThemeMode.Dark,
                    onClick = { onThemeModeChange(ThemeMode.Dark) },
                    label = { Text(stringResource(R.string.theme_dark)) },
                )
            }
        }

        FilterChip(
            selected = false,
            onClick = onLogout,
            label = { Text(stringResource(R.string.cd_logout)) },
            leadingIcon = {
                Icon(Icons.Outlined.Logout, contentDescription = null)
            },
        )
        // Clearance above flat bottom navigation.
        Spacer(modifier = Modifier.height(72.dp))
    }
}
