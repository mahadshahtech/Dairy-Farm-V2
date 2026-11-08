package com.dairyfarm.app.ui.expenses

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.data.local.entity.ExpenseCategoryEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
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
import com.dairyfarm.core.designsystem.TransactionRow
import java.io.File
import java.time.LocalDate

@Composable
fun ExpensesHubScreen(
    onList: () -> Unit,
    onCategories: () -> Unit,
    onMonthly: () -> Unit,
    onAddExpense: () -> Unit,
    onOpenReports: (() -> Unit)? = null,
    vm: ExpenseHubViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val cc = state.currencyCode
    val categoryChart = state.topCategories.mapNotNull { it.second.toFloatOrNull() }
    val hasCategoryChart = categoryChart.size >= 2 && categoryChart.any { it > 0.001f }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
    ) {
        SectionHeader(
            title = "Expenses",
            subtitle = "Farm costs offline — sync when online.",
        )

        ModulePrimaryCta(
            text = "Add expense",
            onClick = onAddExpense,
            iconKind = DairyFarmIconKind.AddExpense,
        )

        if (state.loading) {
            LoadingSkeleton(lines = 5)
        } else {
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            HighlightStatCard(
                label = "This month’s expenses",
                value = DisplayFormat.money(cc, state.monthAmount),
                caption = "${state.monthCount} entries · tap for monthly detail",
                onClick = onMonthly,
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                CompactMetricCard(
                    label = "Today",
                    value = DisplayFormat.money(cc, state.todayAmount),
                    iconKind = DairyFarmIconKind.Expense,
                    valueColor = DairyFarmColors.ExpenseCoral,
                    modifier = Modifier.weight(1f),
                )
                CompactMetricCard(
                    label = "Today’s entries",
                    value = state.todayCount.toString(),
                    iconKind = DairyFarmIconKind.History,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 40,
                )
            }

            DairyFarmSectionLabel("Category breakdown")
            DairyFarmSurfaceCard(onClick = onMonthly) {
                if (hasCategoryChart) {
                    ProfitTrendChart(
                        values = categoryChart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        barColor = DairyFarmColors.ExpenseCoral,
                    )
                    Spacer(Modifier.height(DairyFarmSpacing.xs))
                    state.topCategories.forEach { (name, amount) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                name,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                DisplayFormat.moneyRs(amount),
                                style = MaterialTheme.typography.labelMedium,
                                color = DairyFarmColors.ExpenseCoral,
                            )
                        }
                    }
                } else {
                    Text("No category totals yet", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Save an expense to see this month’s mix.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }

            DairyFarmSectionLabel("Recent expenses")
            if (state.recent.isEmpty()) {
                EmptyState(
                    title = "No recent expenses",
                    message = "Latest costs appear here after you save one.",
                )
            } else {
                state.recent.forEach { expense ->
                    TransactionRow(
                        title = expense.description,
                        subtitle = state.categoryNames[expense.categoryId] ?: "Category",
                        amount = DisplayFormat.moneyRs(expense.amount),
                        meta = expense.expenseDate,
                        iconKind = DairyFarmIconKind.Expense,
                        onClick = onList,
                    )
                }
                TextButton(onClick = onList) { Text("View all expenses") }
            }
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
                QuickActionTile("History", DairyFarmIconKind.History, onList, Modifier.weight(1f))
                QuickActionTile("Categories", DairyFarmIconKind.Categories, onCategories, Modifier.weight(1f))
                QuickActionTile("Monthly", DairyFarmIconKind.Calendar, onMonthly, Modifier.weight(1f))
            }
        }

        if (state.canExportReports && onOpenReports != null) {
            DairyFarmSectionLabel("Reports")
            ExportActionRow(
                onExcel = onOpenReports,
                onPdf = onOpenReports,
                footnote = "Opens Reports. Expense Excel/PDF need an online connection.",
            )
        }
        Spacer(Modifier.height(DairyFarmSpacing.sm))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesListScreen(
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    vm: ExpensesListViewModel = hiltViewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var confirmVoid by remember { mutableStateOf<ExpenseEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expenses", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd, containerColor = DairyFarmColors.ForestGreen) {
                Icon(Icons.Outlined.Add, "Add expense", tint = MaterialTheme.colorScheme.onPrimary)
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
            SearchField(value = state.query, onValueChange = vm::setQuery, placeholder = "Search expenses")
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
            ) {
                PremiumTextField(
                    value = state.fromDate,
                    onValueChange = vm::setFrom,
                    label = "From",
                    modifier = Modifier.weight(1f),
                )
                PremiumTextField(
                    value = state.toDate,
                    onValueChange = vm::setTo,
                    label = "To",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            DairyFarmChipRow(
                options = state.categories.values
                    .filter { it.status == "ACTIVE" }
                    .sortedBy { it.sortOrder }
                    .map { ChipOption(it.id, it.name) },
                selectedId = state.categoryId,
                onSelect = vm::setCategory,
            )
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            DairyFarmSurfaceCard {
                Text(
                    "${DisplayFormat.count(state.totals.count)} expenses · ${DisplayFormat.moneyRs(state.totals.totalAmount)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = DairyFarmColors.ExpenseCoral,
                )
            }
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            if (state.expenses.isEmpty()) {
                EmptyState(
                    title = "No expenses",
                    message = "Use + to record a farm expense.",
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(state.expenses, key = { it.id }) { expense ->
                        val catName = state.categories[expense.categoryId]?.name ?: "Category"
                        TransactionRow(
                            title = expense.description,
                            subtitle = catName,
                            amount = DisplayFormat.moneyRs(expense.amount),
                            meta = expense.expenseDate,
                            iconKind = DairyFarmIconKind.Expense,
                            onClick = { onOpen(expense.id) },
                        )
                        TextButton(onClick = { confirmVoid = expense }) { Text("Void") }
                    }
                }
            }
        }
    }

    confirmVoid?.let { expense ->
        AlertDialog(
            onDismissRequest = { confirmVoid = null },
            title = { Text("Void expense?") },
            text = { Text("This soft-voids the record and excludes it from totals.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.voidExpense(expense.id)
                    confirmVoid = null
                }) { Text("Void") }
            },
            dismissButton = { TextButton(onClick = { confirmVoid = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseFormScreen(
    expenseId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: ExpenseFormViewModel = hiltViewModel(),
) {
    var categoryId by remember { mutableStateOf("") }
    var expenseDate by remember { mutableStateOf(vm.farmToday()) }
    var description by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("unit") }
    var rate by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var receiptPath by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(0L) }
    val categories by vm.categories.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val amount = vm.computeAmount(quantity, rate)
    val canSave = categoryId.isNotBlank() &&
        description.isNotBlank() &&
        rate.isNotBlank() &&
        rate.toBigDecimalOrNull() != null &&
        quantity.isNotBlank() &&
        quantity.toBigDecimalOrNull() != null
    val context = LocalContext.current
    val pickMedia = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val dest = File(context.cacheDir, "receipt_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            if (dest.exists() && dest.length() > 0L) {
                receiptPath = dest.absolutePath
            }
        }
    }

    fun submit() {
        if (!canSave) return
        vm.save(
            expenseId,
            categoryId,
            expenseDate,
            description,
            quantity,
            unit,
            rate,
            notes,
            receiptPath.ifBlank { null },
            version,
        )
    }

    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(expenseId) {
        val existing = vm.loadExpense(expenseId)
        if (existing != null) {
            categoryId = existing.categoryId
            expenseDate = existing.expenseDate
            description = existing.description
            quantity = existing.quantity
            unit = existing.unit
            rate = existing.rate
            notes = existing.notes.orEmpty()
            version = existing.serverVersion
        }
    }
    LaunchedEffect(saved) { if (saved) onSaved() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (expenseId == null) "Add expense" else "Edit expense",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp, shadowElevation = 6.dp) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
                ) {
                    if (error != null) {
                        Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(4.dp))
                    }
                    PremiumActionButton(
                        text = if (expenseId == null) "Save expense" else "Save changes",
                        enabled = canSave,
                        onClick = ::submit,
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen)
                .padding(top = DairyFarmSpacing.xs, bottom = DairyFarmSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            Text("Category", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
            if (categories.isEmpty()) {
                Text(
                    "Sync to load categories, or ask an owner to add them.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                DairyFarmChipRow(
                    options = categories.map { ChipOption(it.id, it.name) },
                    selectedId = categoryId,
                    onSelect = { categoryId = it },
                    includeAll = false,
                )
            }
            com.dairyfarm.core.designsystem.FarmDatePickerField(
                value = expenseDate,
                onValueChange = { expenseDate = it },
                label = "Expense date",
                maxDateEpochDay = com.dairyfarm.app.domain.FarmDates.parseOrNull(vm.farmToday())?.toEpochDay(),
            )
            PremiumTextField(value = description, onValueChange = { description = it }, label = "Description")
            Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                PremiumTextField(
                    value = quantity,
                    onValueChange = { quantity = it },
                    label = "Qty",
                    modifier = Modifier.weight(1f),
                )
                PremiumTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = "Unit",
                    modifier = Modifier.weight(1f),
                )
                PremiumTextField(
                    value = rate,
                    onValueChange = { rate = it },
                    label = "Rate",
                    modifier = Modifier.weight(1f),
                )
            }
            Surface(
                shape = DairyFarmShapes.cardSm,
                color = DairyFarmColors.IconExpenseBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Calculated amount", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
                    Text(
                        DisplayFormat.moneyRs(amount),
                        style = MaterialTheme.typography.titleLarge,
                        color = DairyFarmColors.ExpenseCoral,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            PremiumTextField(value = notes, onValueChange = { notes = it }, label = "Notes (optional)", singleLine = false)
            Surface(
                shape = DairyFarmShapes.cardSm,
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, DairyFarmColors.OutlineLight),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        pickMedia.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ColorfulIconTile(kind = DairyFarmIconKind.Expense, size = 36.dp)
                    Spacer(Modifier.width(DairyFarmSpacing.sm))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (receiptPath.isBlank()) "Add receipt photo" else "Receipt attached",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            if (receiptPath.isBlank()) "Optional · uploads after the expense syncs"
                            else "Ready to upload on next sync",
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                    }
                    Icon(Icons.Outlined.Photo, contentDescription = null, tint = DairyFarmColors.MutedText)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseDetailScreen(
    expenseId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    vm: ExpenseDetailViewModel = hiltViewModel(),
) {
    LaunchedEffect(expenseId) { vm.setId(expenseId) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expense detail") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                },
                actions = { TextButton(onClick = onEdit) { Text("Edit") } },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        val e = state.expense
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            if (e == null) LoadingSkeleton()
            else {
                DairyFarmSurfaceCard {
                    Text(e.description, style = MaterialTheme.typography.titleLarge)
                    Text(
                        DisplayFormat.moneyRs(e.amount),
                        style = MaterialTheme.typography.headlineSmall,
                        color = DairyFarmColors.ExpenseCoral,
                    )
                    Text(
                        "${state.category?.name ?: e.categoryId} · ${e.expenseDate}",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
                Text("Qty: ${e.quantity} ${e.unit} @ ${e.rate}", style = MaterialTheme.typography.bodyMedium)
                Text("Notes: ${e.notes ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Receipt: ${e.receiptUploadState.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
                TextButton(onClick = { confirm = true }) { Text("Void expense") }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Void expense?") },
            confirmButton = {
                TextButton(onClick = {
                    vm.void()
                    confirm = false
                    onBack()
                }) { Text("Void") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
    onBack: () -> Unit,
    vm: CategoriesViewModel = hiltViewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<ExpenseCategoryEntity?>(null) }
    var confirmDeactivate by remember { mutableStateOf<ExpenseCategoryEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expense categories") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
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
        ) {
            if (state.canManage) {
                PremiumTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = if (editing == null) "New category name" else "Rename category",
                )
                Spacer(Modifier.height(DairyFarmSpacing.xs))
                PremiumActionButton(
                    text = if (editing == null) "Add category" else "Save rename",
                    enabled = name.isNotBlank(),
                    onClick = {
                        val current = editing
                        vm.save(
                            id = current?.id,
                            name = name,
                            status = current?.status ?: "ACTIVE",
                            sortOrder = current?.sortOrder ?: state.categories.size,
                            version = current?.serverVersion ?: 0,
                        )
                        name = ""
                        editing = null
                    },
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
            } else {
                Text(
                    "Only owners or authorized managers can change categories.",
                    color = DairyFarmColors.MutedText,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
            }
            if (state.categories.isEmpty()) {
                EmptyState(title = "No categories", message = "Categories appear after sync or when an owner adds them.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                    items(state.categories, key = { it.id }) { cat ->
                        Surface(
                            shape = DairyFarmShapes.cardSm,
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(DairyFarmSpacing.cardPad)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        cat.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    StatusBadge(text = cat.status, tonal = cat.status == "ACTIVE")
                                }
                                if (cat.isSystemDefault) {
                                    Text(
                                        "System default",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DairyFarmColors.MutedText,
                                    )
                                }
                                if (state.canManage) {
                                    Row {
                                        TextButton(onClick = {
                                            editing = cat
                                            name = cat.name
                                        }) { Text("Rename") }
                                        if (cat.status == "ACTIVE") {
                                            TextButton(onClick = { confirmDeactivate = cat }) {
                                                Text("Deactivate")
                                            }
                                        } else {
                                            TextButton(onClick = {
                                                vm.save(
                                                    cat.id,
                                                    cat.name,
                                                    "ACTIVE",
                                                    cat.sortOrder,
                                                    cat.serverVersion,
                                                )
                                            }) { Text("Reactivate") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDeactivate?.let { cat ->
        AlertDialog(
            onDismissRequest = { confirmDeactivate = null },
            title = { Text("Deactivate category?") },
            text = { Text("${cat.name} will be hidden from new expenses.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deactivate(cat)
                    confirmDeactivate = null
                }) { Text("Deactivate") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeactivate = null }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyExpensesScreen(
    onBack: () -> Unit,
    onOpenReports: (() -> Unit)? = null,
    vm: MonthlyExpensesViewModel = hiltViewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val chartValues = state.totals.byCategory.values.mapNotNull { it.toFloatOrNull() }
    val hasChart = chartValues.size >= 2 && chartValues.any { it > 0.001f }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Monthly expenses") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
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
                IconButton(onClick = { vm.shift(-1) }) {
                    Icon(Icons.Outlined.ChevronLeft, "Previous")
                }
                Text(
                    state.label.ifBlank { "…" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { vm.shift(1) }) {
                    Icon(Icons.Outlined.ChevronRight, "Next")
                }
            }
            CompactStatCard(
                label = "Total operating expenses",
                value = DisplayFormat.moneyRs(state.totals.totalAmount),
                valueColor = DairyFarmColors.ExpenseCoral,
                modifier = Modifier.fillMaxWidth(),
            )
            CompactStatCard(
                label = "Entries",
                value = state.totals.count.toString(),
                modifier = Modifier.fillMaxWidth(),
            )
            DairyFarmSurfaceCard {
                Text("Category mix", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(DairyFarmSpacing.xs))
                if (hasChart) {
                    ProfitTrendChart(
                        values = chartValues,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp),
                        barColor = DairyFarmColors.ExpenseCoral,
                    )
                } else {
                    Text(
                        "No category totals for this month yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }
            DairyFarmSectionLabel("By category")
            if (state.totals.byCategory.isEmpty()) {
                EmptyState(title = "No expenses", message = "Record expenses to see a breakdown.")
            } else {
                state.totals.byCategory.entries
                    .sortedByDescending { it.value.toDoubleOrNull() ?: 0.0 }
                    .forEach { (catId, amount) ->
                        val name = state.categoryNames[catId] ?: "Category"
                        TransactionRow(
                            title = name,
                            subtitle = "Category total",
                            amount = DisplayFormat.moneyRs(amount),
                            meta = null,
                            iconKind = DairyFarmIconKind.Expense,
                        )
                    }
            }
            if (onOpenReports != null) {
                PremiumActionButton(text = "Export to Excel / PDF", onClick = onOpenReports)
            }
        }
    }
}
