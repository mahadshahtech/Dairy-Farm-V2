package com.dairyfarm.app.ui.milk

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import com.dairyfarm.app.ui.components.PrimaryLoadingButton
import com.dairyfarm.core.designsystem.ChipOption
import com.dairyfarm.core.designsystem.ColorfulIconTile
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.CompactStatCard
import com.dairyfarm.core.designsystem.DairyFarmChipRow
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmShapes
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.core.designsystem.ExportActionRow
import com.dairyfarm.core.designsystem.HighlightStatCard
import com.dairyfarm.core.designsystem.LoadingSkeleton
import com.dairyfarm.core.designsystem.ModulePrimaryCta
import com.dairyfarm.core.designsystem.PremiumActionButton
import com.dairyfarm.core.designsystem.PremiumTextField
import com.dairyfarm.core.designsystem.ProfitTrendChart
import com.dairyfarm.core.designsystem.QuickActionTile
import com.dairyfarm.core.designsystem.SafeFilterChip
import com.dairyfarm.core.designsystem.SearchField
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.StatusBadge
import com.dairyfarm.core.designsystem.SuccessFeedback
import com.dairyfarm.core.designsystem.TransactionRow
import java.time.LocalDate

@Composable
fun MilkHubScreen(
    onCustomers: () -> Unit,
    onSales: () -> Unit,
    onMonthly: () -> Unit,
    onRecordSale: () -> Unit,
    onOpenReports: (() -> Unit)? = null,
    vm: MilkHubViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    val cc = state.currencyCode
    val isQuietDay = !state.loading &&
        state.todaySaleCount == 0 &&
        (state.todayLitres.toDoubleOrNull() ?: 0.0) == 0.0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
    ) {
        SectionHeader(
            title = "Milk",
            subtitle = "Today’s sales and balances — works offline.",
        )

        ModulePrimaryCta(
            text = "Record milk sale",
            onClick = onRecordSale,
            iconKind = DairyFarmIconKind.AddSale,
        )

        if (state.loading) {
            LoadingSkeleton(lines = 4)
        } else {
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            if (isQuietDay) {
                DairyFarmSurfaceCard {
                    Text("No milk sales recorded today", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Tap Record milk sale to log litres. Figures stay at zero until you do.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }

            DairyFarmSectionLabel("Today")
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                CompactMetricCard(
                    label = "Sales",
                    value = state.todaySaleCount.toString(),
                    iconKind = DairyFarmIconKind.Sale,
                    modifier = Modifier.weight(1f),
                )
                CompactMetricCard(
                    label = "Litres sold",
                    value = DisplayFormat.volumeLitres(state.todayLitres),
                    iconKind = DairyFarmIconKind.Milk,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 40,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                CompactMetricCard(
                    label = "Revenue billed",
                    value = DisplayFormat.money(cc, state.todayBilled),
                    iconKind = DairyFarmIconKind.Revenue,
                    valueColor = DairyFarmColors.RevenueGreen,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 80,
                )
                CompactMetricCard(
                    label = "Cash collected",
                    value = DisplayFormat.money(cc, state.todayCashCollected),
                    iconKind = DairyFarmIconKind.Cash,
                    valueColor = DairyFarmColors.RevenueGreen,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 120,
                )
            }

            HighlightStatCard(
                label = "Outstanding balances",
                value = DisplayFormat.money(cc, state.outstandingBalances),
                caption = "${state.activeCustomers} active customers · tap to manage",
                onClick = onCustomers,
            )
        }

        DairyFarmSectionLabel("Shortcuts")
        Surface(
            shape = DairyFarmShapes.card,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = DairyFarmSpacing.sm, horizontal = DairyFarmSpacing.xxs),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                QuickActionTile("Customers", DairyFarmIconKind.Customers, onCustomers, Modifier.weight(1f))
                QuickActionTile("Daily sales", DairyFarmIconKind.History, onSales, Modifier.weight(1f))
                QuickActionTile("Monthly", DairyFarmIconKind.Calendar, onMonthly, Modifier.weight(1f))
            }
        }

        DairyFarmSectionLabel("Monthly overview")
        DairyFarmSurfaceCard(onClick = onMonthly) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorfulIconTile(kind = DairyFarmIconKind.Calendar, size = 40.dp)
                Spacer(Modifier.width(DairyFarmSpacing.sm))
                Column(Modifier.weight(1f)) {
                    Text("View this month", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Litres, billed trend, and per-customer totals",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = DairyFarmColors.MutedText,
                )
            }
        }

        if (state.canExportReports && onOpenReports != null) {
            DairyFarmSectionLabel("Reports")
            ExportActionRow(
                onExcel = onOpenReports,
                onPdf = onOpenReports,
                footnote = "Opens Reports. Excel/PDF use live server data when online.",
            )
        }
        Spacer(Modifier.height(DairyFarmSpacing.sm))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomersListScreen(
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    vm: CustomersViewModel = hiltViewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Customers", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd, containerColor = DairyFarmColors.ForestGreen) {
                Icon(Icons.Outlined.Add, contentDescription = "Add customer", tint = MaterialTheme.colorScheme.onPrimary)
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = DairyFarmSpacing.screen),
        ) {
            SearchField(
                value = state.query,
                onValueChange = vm::setQuery,
                placeholder = "Search name or phone",
            )
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            DairyFarmChipRow(
                options = listOf(
                    ChipOption("ACTIVE", "Active"),
                    ChipOption("INACTIVE", "Inactive"),
                    ChipOption("ALL", "All"),
                ),
                selectedId = state.status,
                onSelect = vm::setStatus,
                includeAll = false,
            )
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            if (state.customers.isEmpty()) {
                EmptyState(
                    title = "No customers yet",
                    message = "Add milk buyers to record sales and track balances.",
                    actionLabel = "Add customer",
                    onAction = onAdd,
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(state.customers, key = { it.id }) { customer ->
                        CustomerCard(customer = customer, onClick = { onOpen(customer.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerCard(customer: CustomerEntity, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = DairyFarmShapes.cardSm,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Row(
            Modifier.padding(DairyFarmSpacing.cardPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    customer.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        customer.phone,
                        customer.defaultMilkRate?.let { DisplayFormat.rateLabel(it) },
                    )
                        .joinToString(" · ")
                        .ifBlank { "No phone" },
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusBadge(
                text = customer.status,
                tonal = customer.status == "ACTIVE",
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerFormScreen(
    customerId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: CustomerFormViewModel = hiltViewModel(),
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("ACTIVE") }
    var rate by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(0L) }
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    var showSuccess by remember { mutableStateOf(false) }

    LaunchedEffect(customerId) {
        val existing = vm.load(customerId)
        if (existing != null) {
            name = existing.name
            phone = existing.phone.orEmpty()
            address = existing.address.orEmpty()
            notes = existing.notes.orEmpty()
            status = existing.status
            rate = existing.defaultMilkRate.orEmpty()
            version = existing.serverVersion
        }
    }
    LaunchedEffect(saved) {
        if (saved) {
            showSuccess = true
            onSaved()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (customerId == null) "Add customer" else "Edit customer") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            PremiumTextField(value = name, onValueChange = { name = it }, label = "Name")
            PremiumTextField(value = phone, onValueChange = { phone = it }, label = "Phone")
            PremiumTextField(value = address, onValueChange = { address = it }, label = "Address", singleLine = false)
            PremiumTextField(value = rate, onValueChange = { rate = it }, label = "Default milk rate")
            PremiumTextField(value = notes, onValueChange = { notes = it }, label = "Notes", singleLine = false)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = status == "ACTIVE",
                    onClick = { status = "ACTIVE" },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text("Active") }
                SegmentedButton(
                    selected = status == "INACTIVE",
                    onClick = { status = "INACTIVE" },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("Inactive") }
            }
            AnimatedVisibility(visible = error != null, enter = fadeIn(), exit = fadeOut()) {
                Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
            }
            SuccessFeedback(visible = showSuccess, message = "Customer saved")
            PremiumActionButton(
                text = "Save",
                onClick = {
                    if (name.isBlank()) return@PremiumActionButton
                    vm.save(customerId, name, phone, address, notes, status, rate, version)
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDetailScreen(
    customerId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddSale: () -> Unit,
    onAddPayment: () -> Unit,
    vm: CustomerDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(customerId) { vm.setCustomerId(customerId) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.customer?.name ?: "Customer") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = { TextButton(onClick = onEdit) { Text("Edit") } },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = DairyFarmSpacing.screen),
        ) {
            state.ledger?.let { ledger ->
                DairyFarmSurfaceCard {
                    Text(
                        "Outstanding ${DisplayFormat.moneyRs(ledger.outstanding)}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "${DisplayFormat.volumeLitres(ledger.totalLitres)} · billed ${DisplayFormat.moneyRs(ledger.totalBilled)} · paid ${DisplayFormat.moneyRs(ledger.totalPaid)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Sales", "Payments", "Details").forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = tab == index,
                        onClick = { tab = index },
                        shape = SegmentedButtonDefaults.itemShape(index, 3),
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            when (tab) {
                0 -> {
                    PremiumActionButton(text = "Record sale", onClick = onAddSale)
                    Spacer(Modifier.height(DairyFarmSpacing.xs))
                    if (state.sales.isEmpty()) {
                        EmptyState(title = "No sales", message = "Record milk sales for this customer.")
                    } else {
                        LazyColumn {
                            items(state.sales, key = { it.id }) { sale ->
                                TransactionRow(
                                    title = "${DisplayFormat.volumeLitres(sale.litres)} · ${sale.saleType}",
                                    subtitle = sale.saleDate,
                                    amount = DisplayFormat.moneyRs(sale.amount),
                                    meta = DisplayFormat.moneyRs(sale.rate),
                                    iconKind = DairyFarmIconKind.Milk,
                                )
                            }
                        }
                    }
                }
                1 -> {
                    PremiumActionButton(text = "Record payment", onClick = onAddPayment)
                    Spacer(Modifier.height(DairyFarmSpacing.xs))
                    if (state.payments.isEmpty()) {
                        EmptyState(title = "No payments", message = "Partial or full payments appear here.")
                    } else {
                        LazyColumn {
                            items(state.payments, key = { it.id }) { pay ->
                                TransactionRow(
                                    title = DisplayFormat.moneyRs(pay.amount),
                                    subtitle = pay.method,
                                    amount = pay.paidOn,
                                    meta = null,
                                    iconKind = DairyFarmIconKind.Revenue,
                                )
                            }
                        }
                    }
                }
                else -> {
                    val c = state.customer
                    if (c == null) LoadingSkeleton()
                    else Column(verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                        DetailLine("Phone", c.phone ?: "—")
                        DetailLine("Address", c.address ?: "—")
                        DetailLine("Status", c.status)
                        DetailLine("Default rate", c.defaultMilkRate?.let { DisplayFormat.moneyRs(it) } ?: "Farm default")
                        DetailLine("Notes", c.notes ?: "—")
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MilkSalesListScreen(
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    vm: MilkSalesViewModel = hiltViewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var confirmVoid by remember { mutableStateOf<MilkSaleEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Daily milk sales") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd, containerColor = DairyFarmColors.ForestGreen) {
                Icon(Icons.Outlined.Add, contentDescription = "Add sale", tint = MaterialTheme.colorScheme.onPrimary)
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = DairyFarmSpacing.screen),
        ) {
            com.dairyfarm.core.designsystem.FarmDatePickerField(
                value = state.filterDate,
                onValueChange = vm::setDate,
                label = "Sale date",
                maxDateEpochDay = com.dairyfarm.app.domain.FarmDates.parseOrNull(vm.farmToday())?.toEpochDay(),
            )
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            DairyFarmSurfaceCard {
                Text(
                    "${DisplayFormat.count(state.totals.count)} sales · ${DisplayFormat.volumeLitres(state.totals.totalLitres)} · ${DisplayFormat.moneyRs(state.totals.totalBilled)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            if (state.sales.isEmpty()) {
                EmptyState(
                    title = "No sales for this day",
                    message = "Tap + to record milk sold.",
                    actionLabel = "Record sale",
                    onAction = onAdd,
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(state.sales, key = { it.id }) { sale ->
                        val name = state.customers[sale.customerId]?.name ?: "Customer"
                        TransactionRow(
                            title = name,
                            subtitle = "${DisplayFormat.volumeLitres(sale.litres)} @ ${DisplayFormat.moneyRs(sale.rate)} · ${sale.saleType}",
                            amount = DisplayFormat.moneyRs(sale.amount),
                            meta = sale.saleDate,
                            iconKind = if (sale.saleType == "CASH") DairyFarmIconKind.Revenue else DairyFarmIconKind.Milk,
                            onClick = { onEdit(sale.id) },
                        )
                        TextButton(onClick = { confirmVoid = sale }) { Text("Void") }
                    }
                }
            }
        }
    }

    confirmVoid?.let { sale ->
        AlertDialog(
            onDismissRequest = { confirmVoid = null },
            title = { Text("Void this sale?") },
            text = { Text("The sale will be soft-voided and excluded from balances.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.voidSale(sale.id)
                    confirmVoid = null
                }) { Text("Void") }
            },
            dismissButton = { TextButton(onClick = { confirmVoid = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MilkSaleFormScreen(
    saleId: String?,
    presetCustomerId: String? = null,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: MilkSaleFormViewModel = hiltViewModel(),
) {
    var customerId by remember { mutableStateOf(presetCustomerId.orEmpty()) }
    var saleDate by remember { mutableStateOf(vm.farmToday()) }
    var litres by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("") }
    var saleType by remember { mutableStateOf("CREDIT") }
    var notes by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(0L) }
    val customers by vm.customers.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val amount = vm.computeAmount(litres, rate)

    LaunchedEffect(Unit) { vm.loadCustomers() }
    LaunchedEffect(saleId) {
        val existing = vm.loadSale(saleId)
        if (existing != null) {
            customerId = existing.customerId
            saleDate = existing.saleDate
            litres = existing.litres
            rate = existing.rate
            saleType = existing.saleType
            notes = existing.notes.orEmpty()
            version = existing.serverVersion
        }
    }
    LaunchedEffect(customerId) {
        if (saleId == null && customerId.isNotBlank() && rate.isBlank()) {
            rate = vm.rateFor(customerId).orEmpty()
        }
    }
    LaunchedEffect(saved) { if (saved) onSaved() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (saleId == null) "Record sale" else "Edit sale") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            Text("Customer", style = MaterialTheme.typography.labelLarge)
            if (customers.isEmpty()) {
                Text("Add an active customer first.", color = MaterialTheme.colorScheme.error)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                    items(customers, key = { it.id }) { c ->
                        SafeFilterChip(
                            selected = customerId == c.id,
                            label = c.name,
                            onClick = { customerId = c.id },
                        )
                    }
                }
            }
            com.dairyfarm.core.designsystem.FarmDatePickerField(
                value = saleDate,
                onValueChange = { saleDate = it },
                label = "Sale date",
                maxDateEpochDay = com.dairyfarm.app.domain.FarmDates.parseOrNull(vm.farmToday())?.toEpochDay(),
            )
            PremiumTextField(value = litres, onValueChange = { litres = it }, label = "Litres")
            PremiumTextField(value = rate, onValueChange = { rate = it }, label = "Rate (Rs.)")
            Text(
                "Amount ${DisplayFormat.moneyRs(amount)}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = saleType == "CASH",
                    onClick = { saleType = "CASH" },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text("Cash") }
                SegmentedButton(
                    selected = saleType == "CREDIT",
                    onClick = { saleType = "CREDIT" },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("Credit") }
            }
            PremiumTextField(value = notes, onValueChange = { notes = it }, label = "Notes", singleLine = false)
            if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            PremiumActionButton(
                text = "Save sale",
                enabled = customerId.isNotBlank() && litres.isNotBlank() && rate.isNotBlank(),
                onClick = {
                    vm.save(saleId, customerId, saleDate, litres, rate, saleType, notes, version)
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlySalesScreen(
    onBack: () -> Unit,
    onOpenReports: (() -> Unit)? = null,
    vm: MonthlySalesViewModel = hiltViewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val hasTrend = state.dailyBilled.any { it > 0.001f }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Monthly overview") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = { vm.shiftMonth(-1) }) {
                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous month")
                }
                Text(
                    state.label.ifBlank { "…" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { vm.shiftMonth(1) }) {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Next month")
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                CompactStatCard(
                    label = "Litres sold",
                    value = DisplayFormat.volumeLitres(state.totals.totalLitres),
                    modifier = Modifier.weight(1f),
                )
                CompactStatCard(
                    label = "Billed",
                    value = DisplayFormat.moneyRs(state.totals.totalBilled),
                    modifier = Modifier.weight(1f),
                    valueColor = DairyFarmColors.RevenueGreen,
                )
            }
            CompactStatCard(
                label = "Sales recorded",
                value = state.totals.count.toString(),
                modifier = Modifier.fillMaxWidth(),
            )
            DairyFarmSurfaceCard {
                Text("Daily billed trend", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(DairyFarmSpacing.xs))
                if (hasTrend) {
                    ProfitTrendChart(
                        values = state.dailyBilled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp),
                        barColor = DairyFarmColors.LeafGreen,
                        negativeBarColor = DairyFarmColors.ExpenseCoral,
                    )
                } else {
                    Text(
                        "No sales in this month yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }
            DairyFarmSectionLabel("By customer")
            if (state.byCustomer.isEmpty()) {
                EmptyState(title = "No customer activity", message = "Sales in this month will appear here.")
            } else {
                state.byCustomer.forEach { row ->
                    TransactionRow(
                        title = row.name,
                        subtitle = "${DisplayFormat.count(row.saleCount)} sales · ${DisplayFormat.volumeLitres(row.litres)}",
                        amount = DisplayFormat.moneyRs(row.billed),
                        meta = null,
                        iconKind = DairyFarmIconKind.Sale,
                    )
                }
            }
            if (onOpenReports != null) {
                PremiumActionButton(text = "Export to Excel / PDF", onClick = onOpenReports)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentFormScreen(
    customerId: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: PaymentFormViewModel = hiltViewModel(),
) {
    var paidOn by remember { mutableStateOf(vm.farmToday()) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("CASH") }
    var notes by remember { mutableStateOf("") }
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()

    LaunchedEffect(customerId) { vm.loadLedger(customerId) }
    LaunchedEffect(saved) { if (saved) onSaved() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Record payment") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            ledger?.let {
                Text(
                    "Outstanding ${DisplayFormat.moneyRs(it.outstanding)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            com.dairyfarm.core.designsystem.FarmDatePickerField(
                value = paidOn,
                onValueChange = { paidOn = it },
                label = "Payment date",
                maxDateEpochDay = com.dairyfarm.app.domain.FarmDates.parseOrNull(vm.farmToday())?.toEpochDay(),
            )
            PremiumTextField(value = amount, onValueChange = { amount = it }, label = "Amount (Rs.)")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                items(listOf("CASH", "BANK", "OTHER")) { m ->
                    SafeFilterChip(selected = method == m, label = m, onClick = { method = m })
                }
            }
            PremiumTextField(value = notes, onValueChange = { notes = it }, label = "Notes", singleLine = false)
            if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            PremiumActionButton(
                text = "Save payment",
                enabled = amount.isNotBlank(),
                onClick = { vm.save(customerId, paidOn, amount, method, notes) },
            )
        }
    }
}
