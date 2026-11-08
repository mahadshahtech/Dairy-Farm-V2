package com.dairyfarm.app.ui.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.R
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.domain.FarmDates
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.auth.SessionSnapshot
import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.sync.CareRepository
import com.dairyfarm.app.data.sync.FinanceRepository
import com.dairyfarm.app.data.sync.SyncProbeRepository
import com.dairyfarm.app.data.sync.SyncScheduler
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.CompactStatCard
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.FarmDatePickerField
import com.dairyfarm.core.designsystem.FarmHeader
import com.dairyfarm.core.designsystem.FinancialSummaryCard
import com.dairyfarm.core.designsystem.LoadingSkeleton
import com.dairyfarm.core.designsystem.LocalDairyFarmExtendedColors
import com.dairyfarm.core.designsystem.OutstandingBalancesRow
import com.dairyfarm.core.designsystem.PremiumHeroCard
import com.dairyfarm.core.designsystem.QuickActionTile
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class HomeDashboardState(
    val loading: Boolean = true,
    val greetingName: String = "",
    val farmName: String = "",
    val farmLocation: String? = null,
    val role: String = "",
    val canViewFinance: Boolean = false,
    val canEditMilk: Boolean = false,
    val canEditExpenses: Boolean = false,
    val canEditPayments: Boolean = false,
    val canEditProduction: Boolean = false,
    val canViewCattle: Boolean = false,
    val canEditCattle: Boolean = false,
    val online: Boolean = true,
    val pendingSync: Int = 0,
    val needsAttention: Int = 0,
    val selectedDate: String = "",
    val farmTimezone: String = "Asia/Karachi",
    val todayLitresProduced: String = "0.000",
    val todayLitresSold: String = "0.000",
    val todayRevenue: String? = null,
    val todayPayments: String? = null,
    val todayExpenses: String? = null,
    val outstandingBalances: String? = null,
    val monthProfit: String? = null,
    /** Last 7 days operating profit (oldest → newest). Empty when finance unavailable. */
    val profitTrend7d: List<Float> = emptyList(),
    val activeCattle: Int = 0,
    val alertCount: Int = 0,
    val topAlerts: List<String> = emptyList(),
    val currencyCode: String = "PKR",
    val error: String? = null,
    val refreshedAtMillis: Long? = null,
)

@HiltViewModel
class HomeDashboardViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val financeRepository: FinanceRepository,
    private val careRepository: CareRepository,
    private val syncProbeRepository: SyncProbeRepository,
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeDashboardState())
    val state: StateFlow<HomeDashboardState> = _state

    private var selectedDate: String = ""

    init {
        refresh()
        viewModelScope.launch {
            authRepository.session.collectLatest { session ->
                if (session != null) observeSync(session.farm.id)
            }
        }
    }

    fun setSelectedDate(date: String) {
        selectedDate = date
        refresh()
    }

    private fun observeSync(farmId: String) {
        viewModelScope.launch {
            syncProbeRepository.observePendingCount(farmId).collectLatest { count ->
                _state.value = _state.value.copy(pendingSync = count)
            }
        }
        viewModelScope.launch {
            syncProbeRepository.observeNeedsAttentionCount(farmId).collectLatest { count ->
                _state.value = _state.value.copy(needsAttention = count)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val session = authRepository.session.value
            if (session == null) {
                _state.value = HomeDashboardState(loading = false, error = "Not signed in")
                return@launch
            }
            // Keep prior metrics visible; only skeleton on first paint.
            val firstPaint = _state.value.refreshedAtMillis == null
            if (firstPaint) {
                _state.value = _state.value.copy(loading = true, error = null)
            } else {
                _state.value = _state.value.copy(error = null)
            }
            try {
                val farmId = session.farm.id
                val perms = session.membership.permissions.orEmpty()
                val isOwner = session.membership.role == "OWNER"
                fun flag(key: String) = isOwner || perms[key] == true

                val canFinance = flag("financeView")
                val farmTz = session.farm.timezone ?: "Asia/Karachi"
                val farmToday = financeRepository.farmToday(farmTz)
                if (selectedDate.isBlank()) selectedDate = farmToday
                val day = selectedDate
                val db = dbManager.dbForFarm(farmId)

                // Local-first: never block the UI on network.
                val t = if (canFinance) financeRepository.localDay(farmId, day) else null
                val monthYm = YearMonth.parse(day.take(7))
                val m = if (canFinance) financeRepository.localMonth(farmId, monthYm) else null
                val prodRows = db.milkProductionDao().listInRange(farmId, day, day)
                    .filter { !it.voided && !it.deleted }
                val litresProduced = prodRows
                    .fold(java.math.BigDecimal.ZERO) { acc, row ->
                        acc + (row.litres.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO)
                    }
                    .setScale(3, java.math.RoundingMode.HALF_UP)
                    .toPlainString()
                val alertList = careRepository.localAlerts(farmId)
                val cattleActive = db.cattleDao().countActive(farmId)
                val trend = if (!canFinance) {
                    emptyList()
                } else {
                    val end = LocalDate.parse(day)
                    (6 downTo 0).map { offset ->
                        val d = end.minusDays(offset.toLong()).toString()
                        financeRepository.localSnapshot(farmId, d, d)
                            .operatingProfit.toFloatOrNull() ?: 0f
                    }
                }

                _state.value = HomeDashboardState(
                    loading = false,
                    greetingName = session.user.fullName.split(" ").firstOrNull().orEmpty(),
                    farmName = session.farm.name,
                    farmLocation = session.farm.address?.takeIf { it.isNotBlank() },
                    role = session.membership.role,
                    canViewFinance = canFinance,
                    canEditMilk = flag("milkSalesEdit"),
                    canEditExpenses = flag("expensesEdit"),
                    canEditPayments = flag("paymentsEdit"),
                    canEditProduction = flag("productionEdit"),
                    canViewCattle = flag("cattleView"),
                    canEditCattle = flag("cattleEdit"),
                    online = isOnline(appContext),
                    pendingSync = _state.value.pendingSync,
                    needsAttention = _state.value.needsAttention,
                    selectedDate = day,
                    farmTimezone = farmTz,
                    todayLitresProduced = litresProduced,
                    todayLitresSold = t?.litresSold ?: "0.000",
                    todayRevenue = if (canFinance) t?.billedRevenue else null,
                    todayPayments = if (canFinance) t?.paymentsCollected else null,
                    todayExpenses = if (canFinance) t?.operatingExpenses else null,
                    outstandingBalances = if (canFinance) t?.outstandingReceivables else null,
                    monthProfit = if (canFinance) m?.operatingProfit else null,
                    profitTrend7d = trend,
                    activeCattle = cattleActive,
                    alertCount = alertList.size,
                    topAlerts = alertList.take(3).map { it.title },
                    currencyCode = session.farm.currencyCode ?: "PKR",
                    refreshedAtMillis = System.currentTimeMillis(),
                )

                // Soft remote refresh — timeouts/failures must not reintroduce skeletons.
                if (canFinance) {
                    val remote = withTimeoutOrNull(8_000) {
                        financeRepository.fetchDashboard(day)
                    }
                    if (remote != null) {
                        val remoteDay = remote["day"] as? Map<*, *>
                        val remoteTodayRevenue = remoteDay?.get("billedRevenue") as? String
                            ?: remote["todayBilledRevenue"] as? String
                        val remoteTodayLitres = remoteDay?.get("litresSold") as? String
                            ?: remote["todayLitresSold"] as? String
                        val remotePayments = remoteDay?.get("paymentsCollected") as? String
                        val remoteExpenses = remoteDay?.get("operatingExpenses") as? String
                        val remoteOutstanding = remote["outstandingReceivables"] as? String
                        @Suppress("UNCHECKED_CAST")
                        val remoteMonth = remote["month"] as? Map<*, *>
                        val remoteMonthProfit = remoteMonth?.get("operatingProfit") as? String
                        _state.value = _state.value.copy(
                            online = isOnline(appContext),
                            todayLitresSold = remoteTodayLitres ?: _state.value.todayLitresSold,
                            todayRevenue = remoteTodayRevenue ?: _state.value.todayRevenue,
                            todayPayments = remotePayments ?: _state.value.todayPayments,
                            todayExpenses = remoteExpenses ?: _state.value.todayExpenses,
                            outstandingBalances = remoteOutstanding ?: _state.value.outstandingBalances,
                            monthProfit = remoteMonthProfit ?: _state.value.monthProfit,
                            refreshedAtMillis = System.currentTimeMillis(),
                        )
                    } else {
                        _state.value = _state.value.copy(online = isOnline(appContext))
                    }
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loading = false,
                    online = isOnline(appContext),
                    error = e.message ?: "Could not load dashboard",
                )
            }
        }
    }

    fun syncNow() {
        syncScheduler.enqueueImmediateSync()
        refresh()
    }

    private fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

@Composable
fun HomeDashboardScreen(
    session: SessionSnapshot,
    onOpenMilkSales: () -> Unit,
    onOpenNewSale: () -> Unit,
    onOpenProduction: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenPaymentsHint: () -> Unit,
    onOpenCattle: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenFinance: () -> Unit,
    vm: HomeDashboardViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val extended = LocalDairyFarmExtendedColors.current
    LaunchedEffect(session.farm.id) { vm.refresh() }

    val displayName = state.greetingName.ifBlank {
        session.user.fullName.split(" ").firstOrNull().orEmpty()
    }
    val greetingRes = when (LocalTime.now().hour) {
        in 5..11 -> R.string.home_greeting_morning
        in 12..16 -> R.string.home_greeting_afternoon
        else -> R.string.home_greeting_evening
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
    ) {
        FarmHeader(
            farmName = state.farmName.ifBlank { session.farm.name },
            location = state.farmLocation ?: session.farm.address,
            alertCount = state.alertCount,
            onAlertsClick = onOpenAlerts,
        )

        PremiumHeroCard(
            painter = painterResource(R.drawable.dairy_farm_hero),
            contentDescription = stringResource(R.string.home_hero_cd),
        )

        Text(
            text = stringResource(greetingRes, displayName.ifBlank { session.user.fullName }),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        AnimatedVisibility(visible = !state.online, enter = fadeIn(), exit = fadeOut()) {
            DairyFarmSurfaceCard(accessibilityLabel = stringResource(R.string.home_offline_banner)) {
                Text(
                    stringResource(R.string.home_offline_banner),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        if (state.pendingSync > 0 || state.needsAttention > 0) {
            DairyFarmSurfaceCard(
                onClick = onOpenSync,
                accessibilityLabel = stringResource(R.string.home_sync_status),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.home_sync_status), style = MaterialTheme.typography.titleSmall)
                        Text(
                            buildString {
                                if (state.pendingSync > 0) append("Pending ${state.pendingSync}")
                                if (state.pendingSync > 0 && state.needsAttention > 0) append(" · ")
                                if (state.needsAttention > 0) append("Attention ${state.needsAttention}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                    }
                    TextButton(onClick = { vm.syncNow() }) {
                        Text(stringResource(R.string.home_sync_now))
                    }
                }
            }
        }

        if (state.loading) {
            LoadingSkeleton(lines = 4)
        }

        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { vm.refresh() }) { Text(stringResource(R.string.home_retry)) }
        }

        if (!state.loading) {
            if (state.canViewFinance && state.selectedDate.isNotBlank()) {
                val farmToday = FarmDates.today(state.farmTimezone)
                FarmDatePickerField(
                    value = state.selectedDate,
                    onValueChange = vm::setSelectedDate,
                    label = "Dashboard day",
                    maxDateEpochDay = FarmDates.parseOrNull(farmToday)?.toEpochDay(),
                    supportingText = "Farm timezone · ${state.farmTimezone}",
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                CompactMetricCard(
                    label = stringResource(R.string.home_metric_production),
                    value = DisplayFormat.volumeLitres(state.todayLitresProduced),
                    iconKind = DairyFarmIconKind.Milk,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 0,
                )
                CompactMetricCard(
                    label = stringResource(R.string.home_metric_litres_sold),
                    value = DisplayFormat.volumeLitres(state.todayLitresSold),
                    iconKind = DairyFarmIconKind.Sale,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 40,
                )
            }

            if (state.canViewFinance) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
                ) {
                    CompactMetricCard(
                        label = "Billed sales",
                        value = DisplayFormat.money(state.currencyCode, state.todayRevenue),
                        iconKind = DairyFarmIconKind.Revenue,
                        valueColor = extended.revenue,
                        modifier = Modifier.weight(1f),
                        enterDelayMs = 80,
                    )
                    CompactMetricCard(
                        label = "Payments in",
                        value = DisplayFormat.money(state.currencyCode, state.todayPayments),
                        iconKind = DairyFarmIconKind.Cash,
                        modifier = Modifier.weight(1f),
                        enterDelayMs = 100,
                    )
                }
                CompactMetricCard(
                    label = stringResource(R.string.home_metric_expenses),
                    value = DisplayFormat.money(state.currencyCode, state.todayExpenses),
                    iconKind = DairyFarmIconKind.Expense,
                    valueColor = extended.expense,
                    modifier = Modifier.fillMaxWidth(),
                    enterDelayMs = 120,
                )

                FinancialSummaryCard(
                    title = stringResource(R.string.home_metric_month_profit),
                    amount = DisplayFormat.money(state.currencyCode, state.monthProfit),
                    onClick = onOpenFinance,
                    chartValues = state.profitTrend7d,
                    chartEmptyLabel = stringResource(R.string.home_profit_trend_empty),
                )

                OutstandingBalancesRow(
                    label = stringResource(R.string.home_metric_outstanding),
                    amount = DisplayFormat.money(state.currencyCode, state.outstandingBalances),
                    onClick = onOpenFinance,
                )
            } else if (
                state.todayLitresProduced == "0.000" &&
                state.todayLitresSold == "0.000"
            ) {
                Text(
                    stringResource(R.string.home_empty_metrics),
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                CompactStatCard(
                    label = stringResource(R.string.home_metric_cattle),
                    value = state.activeCattle.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = onOpenCattle,
                )
                CompactStatCard(
                    label = stringResource(R.string.home_metric_alerts),
                    value = state.alertCount.toString(),
                    valueColor = if (state.alertCount > 0) DairyFarmColors.ExpenseCoral
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAlerts,
                )
            }

            if (state.topAlerts.isNotEmpty()) {
                DairyFarmSurfaceCard {
                    state.topAlerts.forEach { alert ->
                        Text("• $alert", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = onOpenAlerts) {
                        Text(stringResource(R.string.home_view_alerts))
                    }
                }
            }

            DairyFarmSectionLabel(stringResource(R.string.home_section_quick))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (state.canEditProduction) {
                    QuickActionTile(
                        label = stringResource(R.string.home_action_production),
                        iconKind = DairyFarmIconKind.AddMilk,
                        onClick = onOpenProduction,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.canEditMilk) {
                    QuickActionTile(
                        label = stringResource(R.string.home_action_sale),
                        iconKind = DairyFarmIconKind.AddSale,
                        onClick = onOpenNewSale,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.canEditExpenses) {
                    QuickActionTile(
                        label = stringResource(R.string.home_action_expense),
                        iconKind = DairyFarmIconKind.AddExpense,
                        onClick = onOpenExpenses,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.canEditCattle || state.canViewCattle) {
                    QuickActionTile(
                        label = stringResource(R.string.home_action_cattle),
                        iconKind = DairyFarmIconKind.AddCattle,
                        onClick = onOpenCattle,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Clearance so quick actions scroll fully above the flat bottom navigation.
        Spacer(Modifier.height(72.dp))
    }
}
