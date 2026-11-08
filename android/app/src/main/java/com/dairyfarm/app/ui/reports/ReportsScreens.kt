package com.dairyfarm.app.ui.reports

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.sync.ReportsRepository
import com.dairyfarm.app.domain.CustomerStatementLocal
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.core.designsystem.ChipOption
import com.dairyfarm.core.designsystem.ColorfulIconTile
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.CompactNavRow
import com.dairyfarm.core.designsystem.DairyFarmChipRow
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.core.designsystem.ExportActionRow
import com.dairyfarm.core.designsystem.HighlightStatCard
import com.dairyfarm.core.designsystem.LoadingSkeleton
import com.dairyfarm.core.designsystem.PremiumActionButton
import com.dairyfarm.core.designsystem.PremiumTextField
import com.dairyfarm.core.designsystem.ReportExportCard
import com.dairyfarm.core.designsystem.SafeFilterChip
import com.dairyfarm.core.designsystem.SecondaryButton
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.SuccessFeedback
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val reportsRepository: ReportsRepository,
) : ViewModel() {
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _lastFile = MutableStateFlow<File?>(null)
    val lastFile: StateFlow<File?> = _lastFile
    private val _statement = MutableStateFlow<CustomerStatementLocal?>(null)
    val statement: StateFlow<CustomerStatementLocal?> = _statement
    private val _history = MutableStateFlow<List<File>>(emptyList())
    val history: StateFlow<List<File>> = _history

    fun canExport() = reportsRepository.canExportReports()

    fun refreshHistory() {
        _history.value = reportsRepository.listExportHistory()
    }

    fun shareIntent(file: File): Intent {
        val mime = when {
            file.name.endsWith(".pdf", true) -> "application/pdf"
            file.name.endsWith(".xlsx", true) ->
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            else -> "application/octet-stream"
        }
        return reportsRepository.shareFile(file, mime)
    }

    fun exportXlsx(
        reportType: String,
        fromDate: String?,
        toDate: String?,
        yearMonth: String?,
        customerId: String?,
    ) {
        if (!canExport()) {
            _error.value = "Missing reportsExport permission"
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                _lastFile.value = reportsRepository.downloadXlsx(
                    reportType,
                    fromDate,
                    toDate,
                    yearMonth,
                    customerId,
                )
                refreshHistory()
            } catch (e: Exception) {
                _error.value = e.message ?: "Export failed — request kept; retry when online"
            } finally {
                _busy.value = false
            }
        }
    }

    fun exportPdf(
        reportType: String,
        fromDate: String?,
        toDate: String?,
        yearMonth: String?,
        customerId: String?,
        invoiceId: String? = null,
    ) {
        if (!canExport()) {
            _error.value = "Missing reportsExport permission"
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                _lastFile.value = reportsRepository.downloadPdf(
                    reportType,
                    fromDate,
                    toDate,
                    yearMonth,
                    customerId,
                    invoiceId,
                )
                refreshHistory()
            } catch (e: Exception) {
                _error.value = e.message ?: "Export failed — request kept; retry when online"
            } finally {
                _busy.value = false
            }
        }
    }

    fun loadLocalStatement(customerId: String, fromDate: String, toDate: String) {
        viewModelScope.launch {
            _statement.value = reportsRepository.localProvisionalStatement(
                customerId,
                fromDate,
                toDate,
            )
        }
    }

    fun createInvoiceAndPdf(milkSaleId: String) {
        if (!canExport()) {
            _error.value = "Missing reportsExport permission"
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                val created = reportsRepository.createInvoice(milkSaleId)
                @Suppress("UNCHECKED_CAST")
                val inv = created["invoice"] as? Map<String, Any?>
                val id = inv?.get("id") as? String ?: error("Invoice id missing")
                _lastFile.value = reportsRepository.downloadInvoicePdf(id)
                refreshHistory()
            } catch (e: Exception) {
                _error.value = e.message ?: "Invoice export failed"
            } finally {
                _busy.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsHubScreen(
    onBack: () -> Unit,
    onExcel: () -> Unit,
    onPdf: () -> Unit,
    onStatements: () -> Unit,
    onHistory: () -> Unit,
) {
    ReportsScaffold(onBack = onBack) { padding ->
        ReportsBody(padding) {
            SectionHeader(
                title = "Reports",
                subtitle = "Professional exports from live farm records.",
            )
            DairyFarmSectionLabel("Downloads")
            ReportExportCard(
                title = "Export to Excel",
                subtitle = "Workbooks for sales, expenses, cattle, and more",
                onClick = onExcel,
                iconKind = DairyFarmIconKind.Excel,
            )
            ReportExportCard(
                title = "Export to PDF",
                subtitle = "Shareable summaries for print or WhatsApp",
                onClick = onPdf,
                iconKind = DairyFarmIconKind.Pdf,
            )
            Text(
                "Server exports need an internet connection. Files stay on this device after download.",
                style = MaterialTheme.typography.labelSmall,
                color = DairyFarmColors.MutedText,
            )
            DairyFarmSectionLabel("Records")
            CompactNavRow(
                title = "Customer statements",
                subtitle = "Balances that reconcile",
                icon = Icons.Outlined.Description,
                onClick = onStatements,
            )
            CompactNavRow(
                title = "Export history",
                subtitle = "Open or share saved files",
                icon = Icons.Outlined.History,
                onClick = onHistory,
            )
        }
    }
}

private val ExcelReportOptions = listOf(
    "milk_sales" to "Milk sales",
    "customer_balances" to "Customer balances",
    "expenses" to "Expenses",
    "expense_categories" to "Expense categories",
    "pnl" to "Profit & loss",
    "cattle" to "Cattle",
    "milk_production" to "Milk production",
    "feed_consumption" to "Feed consumption",
    "veterinary" to "Veterinary",
    "breeding" to "Breeding",
)

private val PdfReportOptions = listOf(
    "financial_summary" to "Financial summary",
    "pnl" to "Profit & loss",
    "milk_sales" to "Milk sales",
    "expenses" to "Expenses",
    "milk_production" to "Milk production",
    "cattle_performance" to "Cattle performance",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExcelExportScreen(onBack: () -> Unit, vm: ReportsViewModel = hiltViewModel()) {
    ExportScreen(
        title = "Export to Excel",
        options = ExcelReportOptions,
        isPdf = false,
        onBack = onBack,
        vm = vm,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfExportScreen(onBack: () -> Unit, vm: ReportsViewModel = hiltViewModel()) {
    ExportScreen(
        title = "Export to PDF",
        options = PdfReportOptions,
        isPdf = true,
        onBack = onBack,
        vm = vm,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportScreen(
    title: String,
    options: List<Pair<String, String>>,
    isPdf: Boolean,
    onBack: () -> Unit,
    vm: ReportsViewModel,
) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val lastFile by vm.lastFile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var reportType by remember { mutableStateOf(options.first().first) }
    var yearMonth by remember { mutableStateOf(YearMonth.now().toString()) }
    var fromDate by remember { mutableStateOf("") }
    var toDate by remember { mutableStateOf("") }
    var useCustom by remember { mutableStateOf(false) }

    ReportsScaffold(title = title, onBack = onBack) { padding ->
        ReportsBody(padding) {
            if (!vm.canExport()) {
                Text(
                    "You need the Reports export permission to download files.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                return@ReportsBody
            }
            Text(
                "Internet required. Files are generated from live server records (not offline drafts).",
                style = MaterialTheme.typography.bodyMedium,
                color = DairyFarmColors.MutedText,
            )
            DairyFarmSectionLabel("Report type")
            DairyFarmChipRow(
                options = options.map { (id, label) -> ChipOption(id, label) },
                selectedId = reportType,
                onSelect = { reportType = it },
                includeAll = false,
            )
            DairyFarmSectionLabel("Period")
            Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                SafeFilterChip(
                    selected = !useCustom,
                    label = "Month",
                    onClick = { useCustom = false },
                )
                SafeFilterChip(
                    selected = useCustom,
                    label = "Custom dates",
                    onClick = { useCustom = true },
                )
            }
            if (useCustom) {
                PremiumTextField(
                    value = fromDate,
                    onValueChange = { fromDate = it },
                    label = "From YYYY-MM-DD",
                )
                PremiumTextField(
                    value = toDate,
                    onValueChange = { toDate = it },
                    label = "To YYYY-MM-DD",
                )
            } else {
                PremiumTextField(
                    value = yearMonth,
                    onValueChange = { yearMonth = it },
                    label = "Year-Month",
                )
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (busy) LoadingSkeleton(lines = 2)
            PremiumActionButton(
                text = if (busy) {
                    "Exporting…"
                } else if (isPdf) {
                    "Export to PDF"
                } else {
                    "Export to Excel"
                },
                loading = busy,
                enabled = !busy,
                onClick = {
                    if (isPdf) {
                        vm.exportPdf(
                            reportType,
                            if (useCustom) fromDate else null,
                            if (useCustom) toDate else null,
                            if (useCustom) null else yearMonth,
                            null,
                        )
                    } else {
                        vm.exportXlsx(
                            reportType,
                            if (useCustom) fromDate else null,
                            if (useCustom) toDate else null,
                            if (useCustom) null else yearMonth,
                            null,
                        )
                    }
                },
            )
            val saved = lastFile
            if (saved != null && !busy) {
                SuccessFeedback(
                    visible = error == null,
                    message = "Saved ${saved.name}",
                )
                PremiumActionButton(
                    text = "Share file",
                    onClick = {
                        context.startActivity(Intent.createChooser(vm.shareIntent(saved), "Share report"))
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerStatementScreen(onBack: () -> Unit, vm: ReportsViewModel = hiltViewModel()) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val statement by vm.statement.collectAsStateWithLifecycle()
    val lastFile by vm.lastFile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var customerId by remember { mutableStateOf("") }
    var yearMonth by remember { mutableStateOf(YearMonth.now().toString()) }
    var fromDate by remember { mutableStateOf(YearMonth.now().atDay(1).toString()) }
    var toDate by remember { mutableStateOf(LocalDate.now().toString()) }

    ReportsScaffold(title = "Customer statements", onBack = onBack) { padding ->
        ReportsBody(padding) {
            PremiumTextField(
                value = customerId,
                onValueChange = { customerId = it },
                label = "Customer ID",
            )
            PremiumTextField(
                value = yearMonth,
                onValueChange = { yearMonth = it },
                label = "Month (server PDF/XLSX)",
            )
            PremiumTextField(
                value = fromDate,
                onValueChange = { fromDate = it },
                label = "Local from",
            )
            PremiumTextField(
                value = toDate,
                onValueChange = { toDate = it },
                label = "Local to",
            )
            SecondaryButton(
                text = "Preview local statement",
                enabled = customerId.isNotBlank(),
                onClick = { vm.loadLocalStatement(customerId, fromDate, toDate) },
            )
            statement?.let { StatementSummary(it) }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (busy) LoadingSkeleton(lines = 2)
            if (vm.canExport()) {
                PremiumActionButton(
                    text = if (busy) "Downloading…" else "Download PDF statement (online)",
                    loading = busy,
                    enabled = customerId.isNotBlank() && !busy,
                    onClick = {
                        vm.exportPdf("customer_statement", null, null, yearMonth, customerId)
                    },
                )
                PremiumActionButton(
                    text = if (busy) "Downloading…" else "Download Excel statement (online)",
                    loading = busy,
                    enabled = customerId.isNotBlank() && !busy,
                    onClick = {
                        vm.exportXlsx("customer_statement", null, null, yearMonth, customerId)
                    },
                )
            } else {
                Text(
                    "You need the Reports export permission to download statements.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            val saved = lastFile
            if (saved != null && !busy) {
                SuccessFeedback(visible = error == null, message = "Saved ${saved.name}")
                PremiumActionButton(
                    text = "Share ${saved.name}",
                    onClick = {
                        context.startActivity(Intent.createChooser(vm.shareIntent(saved), "Share statement"))
                    },
                )
            }
        }
    }
}

@Composable
private fun StatementSummary(s: CustomerStatementLocal) {
    if (s.provisional) {
        Text(
            "PROVISIONAL — pending sync exists; not authoritative.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    HighlightStatCard(
        label = "Closing balance",
        value = DisplayFormat.moneyRs(s.closingBalance),
        caption = "${s.customerName} · ${s.fromDate} → ${s.toDate}",
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Billed",
            value = DisplayFormat.moneyRs(s.totalBilled),
            iconKind = DairyFarmIconKind.Revenue,
            valueColor = DairyFarmColors.RevenueGreen,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Collected",
            value = DisplayFormat.moneyRs(s.totalCollected),
            iconKind = DairyFarmIconKind.Cash,
            valueColor = DairyFarmColors.RevenueGreen,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
    ) {
        CompactMetricCard(
            label = "Opening",
            value = DisplayFormat.moneyRs(s.openingBalance),
            iconKind = DairyFarmIconKind.History,
            modifier = Modifier.weight(1f),
        )
        CompactMetricCard(
            label = "Litres",
            value = DisplayFormat.volumeLitres(s.totalLitres),
            iconKind = DairyFarmIconKind.History,
            modifier = Modifier.weight(1f),
            enterDelayMs = 40,
        )
    }
    DairyFarmSurfaceCard {
        Text(
            if (s.reconciliationOk) "Balances reconcile" else "Reconciliation mismatch",
            style = MaterialTheme.typography.titleSmall,
            color = if (s.reconciliationOk) DairyFarmColors.RevenueGreen else MaterialTheme.colorScheme.error,
        )
        Text(
            "Outstanding ${DisplayFormat.moneyRs(s.outstanding)} · ${DisplayFormat.count(s.lineCount)} lines",
            style = MaterialTheme.typography.bodySmall,
            color = DairyFarmColors.MutedText,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportHistoryScreen(onBack: () -> Unit, vm: ReportsViewModel = hiltViewModel()) {
    val history by vm.history.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.refreshHistory() }
    ReportsScaffold(title = "Export history", onBack = onBack) { padding ->
        ReportsBody(padding) {
            if (history.isEmpty()) {
                EmptyState(
                    title = "No exports yet",
                    message = "Excel and PDF files saved on this device will appear here.",
                )
            } else {
                history.forEach { file ->
                    val kind = when {
                        file.name.endsWith(".pdf", true) -> DairyFarmIconKind.Pdf
                        file.name.endsWith(".xlsx", true) -> DairyFarmIconKind.Excel
                        else -> DairyFarmIconKind.History
                    }
                    DairyFarmSurfaceCard(
                        onClick = {
                            context.startActivity(Intent.createChooser(vm.shareIntent(file), "Share"))
                        },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorfulIconTile(kind = kind, size = 40.dp)
                            Spacer(Modifier.width(DairyFarmSpacing.sm))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    file.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    when (kind) {
                                        DairyFarmIconKind.Pdf -> "PDF"
                                        DairyFarmIconKind.Excel -> "Excel"
                                        else -> "File"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DairyFarmColors.MutedText,
                                )
                            }
                            Text(
                                "Share",
                                style = MaterialTheme.typography.labelLarge,
                                color = DairyFarmColors.ForestGreen,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceFromSaleScreen(
    milkSaleId: String,
    onBack: () -> Unit,
    vm: ReportsViewModel = hiltViewModel(),
) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val lastFile by vm.lastFile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    ReportsScaffold(title = "Invoice", onBack = onBack) { padding ->
        ReportsBody(padding) {
            DairyFarmSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorfulIconTile(kind = DairyFarmIconKind.Pdf, size = 40.dp)
                    Spacer(Modifier.width(DairyFarmSpacing.sm))
                    Column {
                        Text(
                            "Milk sale",
                            style = MaterialTheme.typography.labelMedium,
                            color = DairyFarmColors.MutedText,
                        )
                        Text(milkSaleId, style = MaterialTheme.typography.titleSmall)
                    }
                }
                Spacer(Modifier.height(DairyFarmSpacing.xs))
                Text(
                    "Unique farm invoice number assigned on the server (INV-YYYYMM-####).",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (busy) LoadingSkeleton(lines = 2)
            if (!vm.canExport()) {
                Text(
                    "You need the Reports export permission to generate an invoice.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            PremiumActionButton(
                text = if (busy) "Generating…" else "Generate invoice PDF",
                loading = busy,
                enabled = vm.canExport() && !busy,
                onClick = { vm.createInvoiceAndPdf(milkSaleId) },
            )
            val saved = lastFile
            if (saved != null && !busy) {
                SuccessFeedback(visible = error == null, message = "Invoice PDF ready")
                PremiumActionButton(
                    text = "Share invoice",
                    onClick = {
                        context.startActivity(Intent.createChooser(vm.shareIntent(saved), "Share invoice"))
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportsScaffold(
    onBack: () -> Unit,
    title: String = "",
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
private fun ReportsBody(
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
