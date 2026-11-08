package com.dairyfarm.app.ui.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.sync.FinanceRepository
import com.dairyfarm.app.domain.FarmDates
import com.dairyfarm.app.domain.LocalFinanceSnapshot
import com.dairyfarm.core.designsystem.ChartCard
import com.dairyfarm.core.designsystem.ColorfulIconTile
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.CompactNavRow
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.core.designsystem.FarmDatePickerField
import com.dairyfarm.core.designsystem.HighlightStatCard
import com.dairyfarm.core.designsystem.LoadingSkeleton
import com.dairyfarm.core.designsystem.PremiumActionButton
import com.dairyfarm.core.designsystem.PremiumTextField
import com.dairyfarm.core.designsystem.ProfitTrendChart
import com.dairyfarm.core.designsystem.SafeFilterChip
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.TransactionRow
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class FinanceViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val financeRepository: FinanceRepository,
) : ViewModel() {
    private val farmTimezone: String?
        get() = authRepository.session.value?.farm?.timezone

    private val _overview = MutableStateFlow<FinanceOverviewUi?>(null)
    val overview: StateFlow<FinanceOverviewUi?> = _overview

    private val _daily = MutableStateFlow<FinanceDailyUi?>(null)
    val daily: StateFlow<FinanceDailyUi?> = _daily

    private val _selectedDay = MutableStateFlow(
        FarmDates.today(null),
    )
    val selectedDay: StateFlow<String> = _selectedDay

    private val _pnl = MutableStateFlow<LocalFinanceSnapshot?>(null)
    val pnl: StateFlow<LocalFinanceSnapshot?> = _pnl

    private val _serverPnl = MutableStateFlow<Map<String, Any?>?>(null)
    val serverPnl: StateFlow<Map<String, Any?>?> = _serverPnl

    private val _trends = MutableStateFlow<List<TrendPoint>>(emptyList())
    val trends: StateFlow<List<TrendPoint>> = _trends

    private val _breakdown = MutableStateFlow<List<BreakdownRow>>(emptyList())
    val breakdown: StateFlow<List<BreakdownRow>> = _breakdown

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _periodLabel = MutableStateFlow(YearMonth.now().toString())
    val periodLabel: StateFlow<String> = _periodLabel

    private var month = YearMonth.parse(FarmDates.today(null).take(7))
    private var customFrom: String? = null
    private var customTo: String? = null

    init {
        val today = financeRepository.farmToday(farmTimezone)
        _selectedDay.value = today
        month = YearMonth.parse(today.take(7))
        _periodLabel.value = month.toString()
    }

    fun canViewFinance(): Boolean {
        val s = authRepository.session.value ?: return false
        if (s.membership.role == "OWNER") return true
        return s.membership.permissions?.get("financeView") == true
    }

    fun farmToday(): String = financeRepository.farmToday(farmTimezone)

    fun setSelectedDay(date: String) {
        if (!FarmDates.isYmd(date)) return
        _selectedDay.value = date
        loadDaily()
        loadOverview()
    }

    private fun activeRange(): Pair<String, String> {
        val from = customFrom
        val to = customTo
        return if (from != null && to != null) {
            from to to
        } else {
            month.atDay(1).toString() to month.atEndOfMonth().toString()
        }
    }

    fun loadOverview() {
        val farmId = authRepository.session.value?.farm?.id ?: return
        if (!canViewFinance()) {
            _error.value = "Finance access is not permitted for this role."
            return
        }
        viewModelScope.launch {
            _error.value = null
            val day = _selectedDay.value
            val daySnap = financeRepository.localDay(farmId, day)
            val (from, to) = activeRange()
            val monthSnap = financeRepository.localSnapshot(farmId, from, to)
            val remote = financeRepository.fetchDashboard(day)
            _periodLabel.value = if (customFrom != null) "$from → $to" else
                month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            _overview.value = FinanceOverviewUi(
                localToday = daySnap,
                localMonth = monthSnap,
                remote = remote,
                monthLabel = _periodLabel.value,
                selectedDate = day,
                farmTimezone = farmTimezone ?: "Asia/Karachi",
            )
        }
    }

    fun loadDaily() {
        val farmId = authRepository.session.value?.farm?.id ?: return
        if (!canViewFinance()) {
            _error.value = "Finance access is not permitted for this role."
            return
        }
        viewModelScope.launch {
            _error.value = null
            val day = _selectedDay.value
            val local = financeRepository.localDay(farmId, day)
            val remote = financeRepository.fetchDaily(day)
            _daily.value = FinanceDailyUi(
                date = day,
                local = local,
                remote = remote,
                farmTimezone = farmTimezone ?: "Asia/Karachi",
            )
        }
    }

    fun loadPnl() {
        val farmId = authRepository.session.value?.farm?.id ?: return
        if (!canViewFinance()) return
        viewModelScope.launch {
            val (from, to) = activeRange()
            _periodLabel.value = if (customFrom != null) "$from → $to" else
                month.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            _pnl.value = financeRepository.localSnapshot(farmId, from, to)
            _serverPnl.value = if (customFrom != null) {
                financeRepository.fetchPnl(null, from, to)
            } else {
                financeRepository.fetchPnl(month.toString(), null, null)
            }
            val remoteBr = financeRepository.fetchBreakdown(from, to)
            val cats = (remoteBr?.get("categories") as? List<*>).orEmpty()
            if (cats.isNotEmpty()) {
                _breakdown.value = cats.mapNotNull { raw ->
                    val m = raw as? Map<*, *> ?: return@mapNotNull null
                    BreakdownRow(
                        name = m["categoryName"] as? String ?: "?",
                        amount = m["totalAmount"] as? String ?: "0.00",
                    )
                }
            } else {
                _breakdown.value = financeRepository.localBreakdown(farmId, from, to).map {
                    BreakdownRow(name = it.categoryName, amount = it.totalAmount)
                }
            }
        }
    }

    fun loadTrends() {
        if (!canViewFinance()) return
        viewModelScope.launch {
            val remote = financeRepository.fetchTrends(6)
            val points = (remote?.get("points") as? List<*>).orEmpty()
            _trends.value = points.mapNotNull { raw ->
                val m = raw as? Map<*, *> ?: return@mapNotNull null
                TrendPoint(
                    label = (m["yearMonth"] as? String)?.takeLast(5) ?: "",
                    revenue = (m["billedRevenue"] as? String)?.toFloatOrNull() ?: 0f,
                    expenses = (m["operatingExpenses"] as? String)?.toFloatOrNull() ?: 0f,
                )
            }
            if (_trends.value.isEmpty()) {
                val farmId = authRepository.session.value?.farm?.id ?: return@launch
                val list = mutableListOf<TrendPoint>()
                var ym = YearMonth.parse(farmToday().take(7)).minusMonths(5)
                repeat(6) {
                    val snap = financeRepository.localMonth(farmId, ym)
                    list += TrendPoint(
                        label = ym.format(DateTimeFormatter.ofPattern("MM/yy")),
                        revenue = snap.billedRevenue.toFloatOrNull() ?: 0f,
                        expenses = snap.operatingExpenses.toFloatOrNull() ?: 0f,
                    )
                    ym = ym.plusMonths(1)
                }
                _trends.value = list
            }
        }
    }

    fun shiftMonth(delta: Long) {
        customFrom = null
        customTo = null
        month = month.plusMonths(delta)
        loadOverview()
        loadPnl()
    }

    fun applyCustomRange(fromDate: String, toDate: String) {
        customFrom = fromDate
        customTo = toDate
        loadOverview()
        loadPnl()
    }

    fun applyMonth(yearMonth: YearMonth) {
        customFrom = null
        customTo = null
        month = yearMonth
        loadOverview()
        loadPnl()
    }
}

data class FinanceOverviewUi(
    val localToday: LocalFinanceSnapshot,
    val localMonth: LocalFinanceSnapshot,
    val remote: Map<String, Any?>?,
    val monthLabel: String,
    val selectedDate: String,
    val farmTimezone: String,
)

data class FinanceDailyUi(
    val date: String,
    val local: LocalFinanceSnapshot,
    val remote: Map<String, Any?>?,
    val farmTimezone: String,
)

data class TrendPoint(val label: String, val revenue: Float, val expenses: Float)
data class BreakdownRow(val name: String, val amount: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceHubScreen(
    onBack: () -> Unit,
    onDaily: () -> Unit,
    onOverview: () -> Unit,
    onPnl: () -> Unit,
    onBreakdown: () -> Unit,
    onTrends: () -> Unit,
    onPeriod: () -> Unit,
) {
    FinanceScaffold(onBack = onBack) { padding ->
        FinanceBody(padding) {
            SectionHeader(
                title = "Finance",
                subtitle = "Real sales, payments, and expenses. Exports live in Reports.",
            )
            DairyFarmSectionLabel("Insights")
            CompactNavRow(
                title = "Daily finance",
                subtitle = "Pick a date — production, sales, P&L, feed use",
                icon = Icons.Outlined.DateRange,
                onClick = onDaily,
            )
            CompactNavRow(
                title = "Revenue overview",
                subtitle = "Selected day and period billed revenue",
                icon = Icons.Outlined.TrendingUp,
                onClick = onOverview,
            )
            CompactNavRow(
                title = "Profit & loss",
                subtitle = "Margins and category mix",
                icon = Icons.Outlined.Assessment,
                onClick = onPnl,
            )
            CompactNavRow(
                title = "Expense breakdown",
                subtitle = "Spend by category",
                icon = Icons.Outlined.PieChart,
                onClick = onBreakdown,
            )
            CompactNavRow(
                title = "Trends",
                subtitle = "Multi-month revenue and expenses",
                icon = Icons.Outlined.ShowChart,
                onClick = onTrends,
            )
            CompactNavRow(
                title = "Date / period",
                subtitle = "Month or custom range",
                icon = Icons.Outlined.DateRange,
                onClick = onPeriod,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceDailyScreen(
    onBack: () -> Unit,
    vm: FinanceViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { vm.loadDaily() }
    val daily by vm.daily.collectAsStateWithLifecycle()
    val selected by vm.selectedDay.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val todayFarm = remember { vm.farmToday() }
    val maxEpoch = remember(todayFarm) {
        FarmDates.parseOrNull(todayFarm)?.toEpochDay()
    }

    FinanceScaffold(title = "Daily finance", onBack = onBack) { padding ->
        FinanceBody(padding) {
            FarmDatePickerField(
                value = selected,
                onValueChange = vm::setSelectedDay,
                label = "Business date",
                maxDateEpochDay = maxEpoch,
                supportingText = "Defaults to today in the farm timezone. System audit times are not editable.",
            )
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            SafeFilterChip(
                selected = selected == todayFarm,
                label = "Jump to today",
                onClick = { vm.setSelectedDay(todayFarm) },
            )
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            val message = error
            val d = daily
            when {
                message != null -> Text(message, color = MaterialTheme.colorScheme.error)
                d == null -> LoadingSkeleton(lines = 8)
                else -> DailyContent(d)
            }
        }
    }
}

@Composable
private fun DailyContent(d: FinanceDailyUi) {
    val remote = d.remote
    val snap = d.local
    val billed = remote?.get("billedRevenue")?.toString() ?: snap.billedRevenue
    val payments = remote?.get("paymentsCollected")?.toString() ?: snap.paymentsCollected
    val expenses = remote?.get("operatingExpenses")?.toString() ?: snap.operatingExpenses
    val profit = remote?.get("operatingProfit")?.toString() ?: snap.operatingProfit
    val litresSold = remote?.get("litresSold")?.toString() ?: snap.litresSold
    val litresProduced = remote?.get("litresProduced")?.toString() ?: snap.litresProduced
    val outstanding = remote?.get("outstandingReceivables")?.toString() ?: snap.outstandingReceivables
    val periodClosed = remote?.get("periodClosed") as? Boolean == true
    val tz = remote?.get("timezone")?.toString() ?: d.farmTimezone

    if (periodClosed) {
        DairyFarmSurfaceCard {
            Text("Closed month", style = MaterialTheme.typography.titleSmall)
            Text(
                "This date falls in a closed accounting month. Viewing is allowed; new edits may sync as needs attention.",
                style = MaterialTheme.typography.bodySmall,
                color = DairyFarmColors.MutedText,
            )
        }
    }
    SectionHeader(
        title = d.date,
        subtitle = "Farm timezone · $tz",
    )
    HighlightStatCard(
        label = "Daily operating profit",
        value = DisplayFormat.moneyRs(profit),
        caption = "Billed revenue − expenses (payments are not revenue)",
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Billed sales",
            value = DisplayFormat.moneyRs(billed),
            iconKind = DairyFarmIconKind.Revenue,
            valueColor = DairyFarmColors.RevenueGreen,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Payments in",
            value = DisplayFormat.moneyRs(payments),
            iconKind = DairyFarmIconKind.Cash,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Expenses",
            value = DisplayFormat.moneyRs(expenses),
            iconKind = DairyFarmIconKind.Expense,
            valueColor = DairyFarmColors.ExpenseCoral,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Outstanding",
            value = DisplayFormat.moneyRs(outstanding),
            iconKind = DairyFarmIconKind.Cash,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Litres sold",
            value = DisplayFormat.volumeLitres(litresSold),
            iconKind = DairyFarmIconKind.History,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Produced",
            value = DisplayFormat.volumeLitres(litresProduced),
            iconKind = DairyFarmIconKind.History,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    DairyFarmSectionLabel("Feed & medication (stock care)")
    val feedMed = remote?.get("feedMedication") as? Map<*, *>
    if (feedMed == null) {
        Text(
            "Offline or care summary unavailable — money metrics still shown from local records.",
            style = MaterialTheme.typography.bodySmall,
            color = DairyFarmColors.MutedText,
        )
    } else {
        DairyFarmSurfaceCard {
            Text(
                "Care activities: ${feedMed["activityCount"] ?: 0}",
                style = MaterialTheme.typography.bodyMedium,
            )
            @Suppress("UNCHECKED_CAST")
            val feed = (feedMed["feedConsumption"] as? List<*>).orEmpty()
            @Suppress("UNCHECKED_CAST")
            val med = (feedMed["medicationConsumption"] as? List<*>).orEmpty()
            if (feed.isEmpty() && med.isEmpty()) {
                Text("No feed/medication stock use on this date.", color = DairyFarmColors.MutedText)
            }
            feed.forEach { raw ->
                val m = raw as? Map<*, *> ?: return@forEach
                val qty = DisplayFormat.volume(m["qtyBase"]?.toString())
                Text(
                    "Feed · ${m["itemName"]} · $qty base (${m["lines"]} lines)",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            med.forEach { raw ->
                val m = raw as? Map<*, *> ?: return@forEach
                val qty = DisplayFormat.volume(m["qtyBase"]?.toString())
                Text(
                    "Medication · ${m["itemName"]} · $qty base (${m["lines"]} lines)",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    DairyFarmSectionLabel("Accounting notes")
    DairyFarmSurfaceCard {
        val notes = (remote?.get("accountingNotes") as? List<*>)?.mapNotNull { it?.toString() }
            ?: listOf(
                "Billed revenue includes unpaid credit sales.",
                "Payments collected are cash — not counted as revenue.",
                "Stock consumption does not create expenses.",
            )
        notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
    }
    if (snap.isProvisional) {
        Text(
            "Includes unsynced local records — figures may change after sync.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceOverviewScreen(
    onBack: () -> Unit,
    vm: FinanceViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { vm.loadOverview() }
    val overview by vm.overview.collectAsStateWithLifecycle()
    val selected by vm.selectedDay.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val todayFarm = remember { vm.farmToday() }
    val maxEpoch = remember(todayFarm) { FarmDates.parseOrNull(todayFarm)?.toEpochDay() }

    FinanceScaffold(title = "Revenue overview", onBack = onBack) { padding ->
        FinanceBody(padding) {
            FarmDatePickerField(
                value = selected,
                onValueChange = vm::setSelectedDay,
                label = "Day snapshot",
                maxDateEpochDay = maxEpoch,
            )
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            val message = error
            val o = overview
            when {
                message != null -> {
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                o == null -> LoadingSkeleton(lines = 6)
                else -> OverviewContent(o)
            }
        }
    }
}

@Composable
private fun OverviewContent(o: FinanceOverviewUi) {
    if (o.localMonth.isProvisional) {
        DairyFarmSurfaceCard {
            Text("Provisional", style = MaterialTheme.typography.titleSmall)
            Text(
                "Includes ${o.localMonth.pendingSaleCount + o.localMonth.pendingExpenseCount} unsynced local record(s).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
    DairyFarmSectionLabel(o.monthLabel)
    HighlightStatCard(
        label = "Operating profit",
        value = DisplayFormat.moneyRs(o.localMonth.operatingProfit),
        caption = if (MoneyLooksNegative(o.localMonth.operatingProfit)) {
            "Operating loss this period"
        } else {
            "Billed revenue minus operating expenses"
        },
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Revenue",
            value = DisplayFormat.moneyRs(o.localMonth.billedRevenue),
            iconKind = DairyFarmIconKind.Revenue,
            valueColor = DairyFarmColors.RevenueGreen,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Expenses",
            value = DisplayFormat.moneyRs(o.localMonth.operatingExpenses),
            iconKind = DairyFarmIconKind.Expense,
            valueColor = DairyFarmColors.ExpenseCoral,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Outstanding",
            value = DisplayFormat.moneyRs(o.localMonth.outstandingReceivables),
            iconKind = DairyFarmIconKind.Cash,
            modifier = Modifier.weight(1f),
            enterDelayMs = 80,
        )
        CompactMetricCard(
            label = "Collected",
            value = DisplayFormat.moneyRs(o.localMonth.paymentsCollected),
            iconKind = DairyFarmIconKind.Cash,
            valueColor = DairyFarmColors.RevenueGreen,
            modifier = Modifier.weight(1f),
            enterDelayMs = 120,
        )
    }
    DairyFarmSectionLabel("Selected day · ${o.selectedDate}")
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Billed",
            value = DisplayFormat.moneyRs(o.localToday.billedRevenue),
            iconKind = DairyFarmIconKind.Revenue,
            valueColor = DairyFarmColors.RevenueGreen,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Litres sold",
            value = DisplayFormat.volumeLitres(o.localToday.litresSold),
            iconKind = DairyFarmIconKind.History,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Payments",
            value = DisplayFormat.moneyRs(o.localToday.paymentsCollected),
            iconKind = DairyFarmIconKind.Cash,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Day expenses",
            value = DisplayFormat.moneyRs(o.localToday.operatingExpenses),
            iconKind = DairyFarmIconKind.Expense,
            valueColor = DairyFarmColors.ExpenseCoral,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    DairyFarmSectionLabel("Period detail")
    DairyFarmSurfaceCard {
        AmountLine(
            "Cost per litre sold",
            o.localMonth.costPerLitreSold?.let { DisplayFormat.moneyPerLitre(it) } ?: "— (no litres sold)",
        )
        AmountLine("Litres produced", DisplayFormat.volumeLitres(o.localMonth.litresProduced))
        AmountLine(
            "Cost per litre produced",
            o.localMonth.costPerLitreProduced?.let { DisplayFormat.moneyPerLitre(it) } ?: "— (no litres produced)",
        )
        AmountLine(
            "Net cash movement (estimate)",
            DisplayFormat.moneyRs(o.localMonth.netCashMovementEstimate),
            valueColor = signedMoneyColor(o.localMonth.netCashMovementEstimate),
        )
    }
    Text(
        "Payments are not revenue. Cost/L produced ≠ cost/L sold. Net cash movement is not a formal cash-flow statement.",
        style = MaterialTheme.typography.bodySmall,
        color = DairyFarmColors.MutedText,
    )
    o.remote?.let { remote ->
        DairyFarmSectionLabel("Server snapshot")
        DairyFarmSurfaceCard {
            Text(
                "After sync",
                style = MaterialTheme.typography.labelMedium,
                color = DairyFarmColors.MutedText,
            )
            Text("Today billed: ${DisplayFormat.moneyRs(remote["todayBilledRevenue"]?.toString())}")
            Text("Outstanding: ${DisplayFormat.moneyRs(remote["outstandingReceivables"]?.toString())}")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancePnlScreen(
    onBack: () -> Unit,
    vm: FinanceViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { vm.loadPnl() }
    val pnl by vm.pnl.collectAsStateWithLifecycle()
    val server by vm.serverPnl.collectAsStateWithLifecycle()
    val breakdown by vm.breakdown.collectAsStateWithLifecycle()
    val periodLabel by vm.periodLabel.collectAsStateWithLifecycle()

    FinanceScaffold(
        title = "Profit & loss",
        onBack = onBack,
        actions = {
            IconButton(onClick = { vm.shiftMonth(-1) }) {
                Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous month")
            }
            IconButton(onClick = { vm.shiftMonth(1) }) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = "Next month")
            }
        },
    ) { padding ->
        FinanceBody(padding) {
            val snap = pnl
            if (snap == null) {
                LoadingSkeleton(lines = 6)
            } else {
                PnlContent(snap, periodLabel, breakdown, server)
            }
        }
    }
}

@Composable
private fun PnlContent(
    snap: LocalFinanceSnapshot,
    periodLabel: String,
    breakdown: List<BreakdownRow>,
    server: Map<String, Any?>?,
) {
    if (snap.isProvisional) {
        DairyFarmSurfaceCard {
            Text(
                "Provisional local totals — sync for finalized figures.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
    }
    DairyFarmSectionLabel(periodLabel)
    Text(
        "${snap.fromDate} → ${snap.toDate}",
        style = MaterialTheme.typography.labelLarge,
        color = DairyFarmColors.MutedText,
    )
    if (snap.billedRevenue == "0.00" && snap.operatingExpenses == "0.00") {
        Text(
            "No sales or expenses in this period.",
            color = DairyFarmColors.MutedText,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    HighlightStatCard(
        label = "Operating profit",
        value = DisplayFormat.moneyRs(snap.operatingProfit),
        caption = if (MoneyLooksNegative(snap.operatingProfit)) {
            "Operating loss this period"
        } else {
            "Billed revenue minus operating expenses"
        },
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Revenue",
            value = DisplayFormat.moneyRs(snap.billedRevenue),
            iconKind = DairyFarmIconKind.Revenue,
            valueColor = DairyFarmColors.RevenueGreen,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Expenses",
            value = DisplayFormat.moneyRs(snap.operatingExpenses),
            iconKind = DairyFarmIconKind.Expense,
            valueColor = DairyFarmColors.ExpenseCoral,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Margin",
            value = snap.profitMarginPercent?.let { "$it%" } ?: "—",
            iconKind = DairyFarmIconKind.Revenue,
            valueColor = signedMoneyColor(snap.operatingProfit),
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Litres sold",
            value = DisplayFormat.volumeLitres(snap.litresSold),
            iconKind = DairyFarmIconKind.History,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    DairyFarmSurfaceCard {
        AmountLine(
            "Profit margin",
            snap.profitMarginPercent?.let { "$it%" } ?: "— (zero revenue)",
            valueColor = signedMoneyColor(snap.operatingProfit),
        )
        AmountLine(
            "Cost per litre sold",
            snap.costPerLitreSold?.let { DisplayFormat.moneyPerLitre(it) } ?: "— (no litres sold)",
        )
    }
    CategoryChart(breakdown)
    server?.let { remote ->
        DairyFarmSectionLabel("Server P&L")
        DairyFarmSurfaceCard {
            Text(
                "Authoritative server P&L",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                "Revenue ${DisplayFormat.moneyRs(remote["billedRevenue"]?.toString())} · Profit ${DisplayFormat.moneyRs(remote["operatingProfit"]?.toString())}",
            )
            val prev = remote["previousPeriod"] as? Map<*, *>
            if (prev != null) {
                Text(
                    "Previous period profit: ${DisplayFormat.moneyRs(prev["operatingProfit"]?.toString())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
        }
    }
}

@Composable
private fun CategoryChart(
    breakdown: List<BreakdownRow>,
    showRows: Boolean = true,
) {
    val amounts = breakdown.map { it.amount.toFloatOrNull() ?: 0f }
    ChartCard(
        title = "Expense categories",
        subtitle = "Category totals for this period",
    ) {
        if (breakdown.isEmpty()) {
            Text(
                "No category spend in this period.",
                style = MaterialTheme.typography.bodySmall,
                color = DairyFarmColors.MutedText,
            )
        } else {
            if (amounts.any { it > 0.001f }) {
                ProfitTrendChart(
                    values = amounts,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp),
                    barColor = DairyFarmColors.ExpenseCoral,
                )
                if (showRows) Spacer(Modifier.height(DairyFarmSpacing.xs))
            } else if (!showRows) {
                Text(
                    "Category amounts are zero for this period.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
            if (showRows) breakdown.forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        row.name,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        DisplayFormat.moneyRs(row.amount),
                        style = MaterialTheme.typography.labelMedium,
                        color = DairyFarmColors.ExpenseCoral,
                    )
                }
            }
        }
    }
}

private fun MoneyLooksNegative(value: String): Boolean =
    value.startsWith("-")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancePeriodScreen(
    onBack: () -> Unit,
    vm: FinanceViewModel = hiltViewModel(),
) {
    val farmToday = remember { vm.farmToday() }
    val thisMonth = remember { YearMonth.parse(farmToday.take(7)) }
    var fromDate by remember { mutableStateOf(thisMonth.atDay(1).toString()) }
    var toDate by remember { mutableStateOf(farmToday) }
    val periodLabel by vm.periodLabel.collectAsStateWithLifecycle()
    val monthFormat = remember { DateTimeFormatter.ofPattern("MMMM yyyy") }
    val lastMonth = thisMonth.minusMonths(1)
    val thisLabel = thisMonth.format(monthFormat)
    val lastLabel = lastMonth.format(monthFormat)
    val maxEpoch = remember(farmToday) { FarmDates.parseOrNull(farmToday)?.toEpochDay() }

    FinanceScaffold(title = "Date / period", onBack = onBack) { padding ->
        FinanceBody(padding) {
            DairyFarmSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorfulIconTile(kind = DairyFarmIconKind.Calendar, size = 40.dp)
                    Spacer(Modifier.width(DairyFarmSpacing.sm))
                    Column {
                        Text(
                            "Active period",
                            style = MaterialTheme.typography.labelMedium,
                            color = DairyFarmColors.MutedText,
                        )
                        Text(periodLabel, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Text(
                "Use a calendar month or a custom inclusive range (farm timezone dates).",
                style = MaterialTheme.typography.bodySmall,
                color = DairyFarmColors.MutedText,
            )
            DairyFarmSectionLabel("Month")
            Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                SafeFilterChip(
                    selected = periodLabel == thisMonth.toString() || periodLabel == thisLabel,
                    label = "This month",
                    onClick = { vm.applyMonth(thisMonth) },
                )
                SafeFilterChip(
                    selected = periodLabel == lastMonth.toString() || periodLabel == lastLabel,
                    label = "Last month",
                    onClick = { vm.applyMonth(lastMonth) },
                )
            }
            DairyFarmSectionLabel("Custom range")
            FarmDatePickerField(
                value = fromDate,
                onValueChange = { fromDate = it },
                label = "From",
                maxDateEpochDay = maxEpoch,
            )
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            FarmDatePickerField(
                value = toDate,
                onValueChange = { toDate = it },
                label = "To",
                maxDateEpochDay = maxEpoch,
            )
            PremiumActionButton(
                text = "Apply custom range",
                enabled = FarmDates.isYmd(fromDate) && FarmDates.isYmd(toDate) && fromDate <= toDate,
                onClick = {
                    vm.applyCustomRange(fromDate, toDate)
                    onBack()
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceBreakdownScreen(
    onBack: () -> Unit,
    vm: FinanceViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { vm.loadPnl() }
    val breakdown by vm.breakdown.collectAsStateWithLifecycle()
    val pnl by vm.pnl.collectAsStateWithLifecycle()
    val periodLabel by vm.periodLabel.collectAsStateWithLifecycle()

    FinanceScaffold(title = "Expense breakdown", onBack = onBack) { padding ->
        FinanceBody(padding) {
            val snap = pnl
            if (snap == null) {
                LoadingSkeleton(lines = 5)
            } else {
                HighlightStatCard(
                    label = "Operating expenses",
                    value = DisplayFormat.moneyRs(snap.operatingExpenses),
                    caption = periodLabel,
                )
                if (breakdown.isEmpty()) {
                    EmptyState(
                        title = "No category spend",
                        message = "No expenses in this period, or they are still offline without sync.",
                    )
                } else {
                    CategoryChart(breakdown, showRows = false)
                    DairyFarmSectionLabel("Categories")
                    breakdown.forEach { row ->
                        TransactionRow(
                            title = row.name,
                            subtitle = "Category total",
                            amount = DisplayFormat.moneyRs(row.amount),
                            meta = null,
                            iconKind = DairyFarmIconKind.Expense,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceTrendsScreen(
    onBack: () -> Unit,
    vm: FinanceViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { vm.loadTrends() }
    val trends by vm.trends.collectAsStateWithLifecycle()

    FinanceScaffold(title = "Financial trends", onBack = onBack) { padding ->
        FinanceBody(padding) {
            if (trends.isEmpty()) {
                EmptyState(
                    title = "No trend data yet",
                    message = "Monthly billed revenue and operating expenses will appear here.",
                )
            } else {
                val latest = trends.last()
                val latestProfit = latest.revenue - latest.expenses
                HighlightStatCard(
                    label = "Latest ${latest.label.ifBlank { "period" }}",
                    value = DisplayFormat.moneyRsFromFloat(latestProfit),
                    caption = "Revenue ${DisplayFormat.moneyFromFloat(latest.revenue)} · Expenses ${DisplayFormat.moneyFromFloat(latest.expenses)}",
                )
                val profits = trends.map { it.revenue - it.expenses }
                val hasMovement = trends.any {
                    kotlin.math.abs(it.revenue) > 0.001f || kotlin.math.abs(it.expenses) > 0.001f
                }
                ChartCard(
                    title = "Operating profit",
                    subtitle = "Revenue minus expenses",
                ) {
                    if (hasMovement && profits.any { kotlin.math.abs(it) > 0.001f }) {
                        ProfitTrendChart(
                            values = profits,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp),
                            barColor = DairyFarmColors.LeafGreen,
                            negativeBarColor = DairyFarmColors.ExpenseCoral,
                        )
                    } else {
                        Text(
                            "No movement in this window.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                    }
                }
                DairyFarmSectionLabel("Months")
                trends.forEach { point ->
                    val profit = point.revenue - point.expenses
                    TransactionRow(
                        title = point.label.ifBlank { "Month" },
                        subtitle = "Rev ${DisplayFormat.moneyFromFloat(point.revenue)} · Exp ${DisplayFormat.moneyFromFloat(point.expenses)}",
                        amount = DisplayFormat.moneyRsFromFloat(profit),
                        meta = if (profit < 0f) "Loss" else "Profit",
                        iconKind = if (profit < 0f) DairyFarmIconKind.Expense else DairyFarmIconKind.Revenue,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinanceScaffold(
    onBack: () -> Unit,
    title: String = "",
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (title.isNotEmpty()) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        content = content,
    )
}

@Composable
private fun FinanceBody(
    padding: PaddingValues,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        content = content,
    )
}

@Composable
private fun AmountLine(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = DairyFarmColors.MutedText,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(DairyFarmSpacing.sm))
        Text(value, style = MaterialTheme.typography.titleSmall, color = valueColor)
    }
}

private fun signedMoneyColor(value: String) =
    if (value.trimStart().startsWith("-")) DairyFarmColors.ExpenseCoral else DairyFarmColors.RevenueGreen

