package com.dairyfarm.app.ui.inventory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dairyfarm.app.data.local.entity.InventoryCategoryEntity
import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import com.dairyfarm.app.data.sync.ItemOnHandRow
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.domain.InventoryUnits
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.core.designsystem.HighlightStatCard
import com.dairyfarm.core.designsystem.LoadingSkeleton
import com.dairyfarm.core.designsystem.ModulePrimaryCta
import com.dairyfarm.core.designsystem.PremiumActionButton
import com.dairyfarm.core.designsystem.PremiumTextField
import com.dairyfarm.core.designsystem.QuickActionTile
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.StatusBadge
import com.dairyfarm.core.designsystem.StatusTone
import com.dairyfarm.core.designsystem.TransactionRow

@Composable
fun InventoryHubScreen(
    onItems: () -> Unit,
    onReceive: () -> Unit,
    onAdjust: () -> Unit,
    onCategories: () -> Unit,
    vm: InventoryHubViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
    ) {
        SectionHeader(
            title = "Inventory",
            subtitle = "Stock on-hand, receipts, and adjustments — syncs when online.",
        )
        if (state.loading) {
            LoadingSkeleton(lines = 4)
        } else {
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            HighlightStatCard(
                label = "Active SKUs",
                value = DisplayFormat.count(state.itemCount),
                caption = "${DisplayFormat.count(state.totalSkusWithStock)} with positive on-hand · ${DisplayFormat.count(state.lowStockCount)} low stock",
                onClick = onItems,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap)) {
                CompactMetricCard(
                    label = "Low stock",
                    value = DisplayFormat.count(state.lowStockCount),
                    iconKind = DairyFarmIconKind.Alert,
                    valueColor = DairyFarmColors.ExpenseCoral,
                    modifier = Modifier.weight(1f),
                )
                CompactMetricCard(
                    label = "In stock",
                    value = DisplayFormat.count(state.totalSkusWithStock),
                    iconKind = DairyFarmIconKind.Feed,
                    modifier = Modifier.weight(1f),
                )
            }
            DairyFarmSectionLabel("Shortcuts")
            if (state.access.canEdit) {
                ModulePrimaryCta(text = "Receive stock", onClick = onReceive, iconKind = DairyFarmIconKind.AddSale)
            }
            // Compact 2×2-style grid: Items | Adjust, then Categories spanning when alone
            val showAdjust = state.access.canAdjust
            val showCategories = state.access.canEdit
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                QuickActionTile(
                    label = "Items",
                    iconKind = DairyFarmIconKind.Feed,
                    onClick = onItems,
                    modifier = Modifier.weight(1f),
                )
                if (showAdjust) {
                    QuickActionTile(
                        label = "Adjust / waste",
                        iconKind = DairyFarmIconKind.History,
                        onClick = onAdjust,
                        modifier = Modifier.weight(1f),
                    )
                } else if (showCategories) {
                    QuickActionTile(
                        label = "Categories",
                        iconKind = DairyFarmIconKind.Categories,
                        onClick = onCategories,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            if (showAdjust && showCategories) {
                QuickActionTile(
                    label = "Categories",
                    iconKind = DairyFarmIconKind.Categories,
                    onClick = onCategories,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(DairyFarmSpacing.sm))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryItemsScreen(
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    vm: InventoryItemsViewModel = hiltViewModel(),
) {
    val access by vm.access.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    var selectedCategory by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Inventory items") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            if (access.canEdit) {
                androidx.compose.material3.FloatingActionButton(onClick = onAdd) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add item")
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = DairyFarmSpacing.screen,
                end = DairyFarmSpacing.screen,
                top = DairyFarmSpacing.xs,
                bottom = 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                ) {
                    FilterChip(
                        selected = selectedCategory.isEmpty(),
                        onClick = {
                            selectedCategory = ""
                            vm.setCategoryFilter("")
                        },
                        label = { Text("All") },
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat.id,
                            onClick = {
                                selectedCategory = cat.id
                                vm.setCategoryFilter(cat.id)
                            },
                            label = { Text(cat.name) },
                        )
                    }
                }
            }
            if (items.isEmpty()) {
                item {
                    EmptyState(
                        title = "No items yet",
                        message = if (access.canEdit) {
                            "Add an item or receive stock against a new SKU."
                        } else {
                            "No items in this category."
                        },
                    )
                }
            } else {
                items(items, key = { it.item.id }) { row ->
                    ItemRow(row, onClick = { onOpen(row.item.id) })
                }
            }
        }
    }
}

@Composable
private fun ItemRow(row: ItemOnHandRow, onClick: () -> Unit) {
    DairyFarmSurfaceCard(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(row.item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "On-hand ${DisplayFormat.volumeLitres(row.onHand, row.item.baseUnit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (row.lowStock) {
                StatusBadge(text = "Low", tone = StatusTone.Warning)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InventoryItemFormScreen(
    itemId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: InventoryItemFormViewModel = hiltViewModel(),
) {
    val access by vm.access.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf("") }
    var baseUnit by remember { mutableStateOf("kg") }
    var reorder by remember { mutableStateOf("0") }
    var notes by remember { mutableStateOf("") }

    LaunchedEffect(itemId) {
        if (itemId != null) {
            vm.loadItem(itemId)?.let { item ->
                name = item.name
                categoryId = item.categoryId
                baseUnit = item.baseUnit
                reorder = item.reorderLevel
                notes = item.notes.orEmpty()
            }
        } else if (categoryId.isEmpty() && categories.isNotEmpty()) {
            categoryId = categories.first().id
        }
    }
    LaunchedEffect(categories) {
        if (categoryId.isEmpty() && categories.isNotEmpty()) categoryId = categories.first().id
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (itemId == null) "New item" else "Edit item") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            if (!access.canEdit) {
                Text("You don’t have permission to edit inventory items.")
                return@Column
            }
            PremiumTextField(value = name, onValueChange = { name = it }, label = "Name")
            Text("Category", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = categoryId == cat.id,
                        onClick = { categoryId = cat.id },
                        label = { Text(cat.name) },
                    )
                }
            }
            Text("Base unit", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                InventoryUnits.ALL.forEach { u ->
                    FilterChip(selected = baseUnit == u, onClick = { baseUnit = u }, label = { Text(u) })
                }
            }
            PremiumTextField(value = reorder, onValueChange = { reorder = it }, label = "Reorder level")
            PremiumTextField(value = notes, onValueChange = { notes = it }, label = "Notes")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PremiumActionButton(
                text = "Save item",
                onClick = {
                    vm.save(itemId, categoryId, name, baseUnit, reorder, notes.takeIf { it.isNotBlank() }, onSaved)
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryItemDetailScreen(
    itemId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onReceive: () -> Unit,
    vm: InventoryItemDetailViewModel = hiltViewModel(),
) {
    val access by vm.access.collectAsStateWithLifecycle()
    val item by vm.itemFlow(itemId).collectAsStateWithLifecycle(initialValue = null)
    val onHand by vm.onHandFlow(itemId).collectAsStateWithLifecycle(initialValue = "0")
    val movements by vm.movementsFlow(itemId).collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(item?.name ?: "Item") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            item?.let { it ->
                HighlightStatCard(
                    label = "On-hand",
                    value = DisplayFormat.volumeLitres(onHand, it.baseUnit),
                    caption = "Reorder at ${DisplayFormat.volumeLitres(it.reorderLevel, it.baseUnit)}",
                )
                if (access.canEdit) {
                    PremiumActionButton(text = "Receive stock", onClick = onReceive)
                    PremiumActionButton(text = "Edit item", onClick = onEdit)
                }
            }
            DairyFarmSectionLabel("Movements")
            if (movements.isEmpty()) {
                EmptyState(title = "No movements", message = "Receipts and adjustments appear here.")
            } else {
                movements.forEach { m -> MovementRow(m) }
            }
        }
    }
}

@Composable
private fun MovementRow(m: InventoryMovementEntity) {
    TransactionRow(
        title = "${m.movementType} · ${DisplayFormat.volumeLitres(m.entryQty, m.entryUnit)}",
        subtitle = m.businessDate + (m.notes?.let { " · $it" } ?: ""),
        amount = DisplayFormat.volume(m.qtyDeltaBase),
        meta = "Δ base",
        iconKind = DairyFarmIconKind.History,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InventoryReceiveScreen(
    presetItemId: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: InventoryReceiveViewModel = hiltViewModel(),
) {
    val access by vm.access.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var itemId by remember { mutableStateOf(presetItemId) }
    var qty by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("kg") }
    var unitCost by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var linkedExpenseId by remember { mutableStateOf("") }
    var businessDate by remember { mutableStateOf(vm.farmToday()) }

    LaunchedEffect(items, presetItemId) {
        if (itemId.isEmpty() && items.isNotEmpty()) itemId = presetItemId.ifEmpty { items.first().id }
        items.firstOrNull { it.id == itemId }?.let { unit = it.baseUnit }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Receive stock") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            if (!access.canEdit) {
                Text("No permission to receive stock.")
                return@Column
            }
            Text("Item", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs),
            ) {
                items.forEach { item ->
                    FilterChip(
                        selected = itemId == item.id,
                        onClick = {
                            itemId = item.id
                            unit = item.baseUnit
                        },
                        label = { Text(item.name) },
                    )
                }
            }
            com.dairyfarm.core.designsystem.FarmDatePickerField(
                value = businessDate,
                onValueChange = { businessDate = it },
                label = "Business date",
                maxDateEpochDay = com.dairyfarm.app.domain.FarmDates.parseOrNull(vm.farmToday())?.toEpochDay(),
            )
            PremiumTextField(value = qty, onValueChange = { qty = it }, label = "Quantity")
            Text("Unit", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs),
            ) {
                vm.units.forEach { u ->
                    FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u) })
                }
            }
            PremiumTextField(value = unitCost, onValueChange = { unitCost = it }, label = "Unit cost (optional)")
            PremiumTextField(value = supplier, onValueChange = { supplier = it }, label = "Supplier")
            PremiumTextField(value = notes, onValueChange = { notes = it }, label = "Notes")
            PremiumTextField(
                value = linkedExpenseId,
                onValueChange = { linkedExpenseId = it },
                label = "Linked expense ID (optional)",
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PremiumActionButton(
                text = "Save receipt",
                onClick = {
                    vm.saveReceipt(
                        itemId = itemId,
                        businessDate = businessDate,
                        entryQty = qty,
                        entryUnit = unit,
                        unitCost = unitCost.takeIf { it.isNotBlank() },
                        supplier = supplier.takeIf { it.isNotBlank() },
                        notes = notes.takeIf { it.isNotBlank() },
                        linkedExpenseId = linkedExpenseId.takeIf { it.isNotBlank() },
                        onDone = onSaved,
                    )
                },
            )
            Spacer(Modifier.height(DairyFarmSpacing.sm))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InventoryAdjustScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: InventoryAdjustViewModel = hiltViewModel(),
) {
    val access by vm.access.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var itemId by remember { mutableStateOf("") }
    var movementType by remember { mutableStateOf("WASTE") }
    var sign by remember { mutableStateOf("-") }
    var qty by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("kg") }
    var notes by remember { mutableStateOf("") }
    var businessDate by remember { mutableStateOf(vm.farmToday()) }

    LaunchedEffect(items) {
        if (itemId.isEmpty() && items.isNotEmpty()) {
            itemId = items.first().id
            unit = items.first().baseUnit
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Adjust / waste") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            if (!access.canAdjust) {
                Text("No permission to adjust inventory.")
                return@Column
            }
            Text("Item", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs),
            ) {
                items.forEach { item ->
                    FilterChip(
                        selected = itemId == item.id,
                        onClick = {
                            itemId = item.id
                            unit = item.baseUnit
                        },
                        label = { Text(item.name) },
                    )
                }
            }
            Text("Movement type", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs),
            ) {
                listOf("WASTE", "ADJUSTMENT", "CORRECTION").forEach { type ->
                    FilterChip(
                        selected = movementType == type,
                        onClick = {
                            movementType = type
                            if (type == "WASTE") sign = "-"
                        },
                        label = { Text(type) },
                    )
                }
            }
            if (movementType != "WASTE") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                    FilterChip(selected = sign == "+", onClick = { sign = "+" }, label = { Text("Increase (+)") })
                    FilterChip(selected = sign == "-", onClick = { sign = "-" }, label = { Text("Decrease (−)") })
                }
            }
            com.dairyfarm.core.designsystem.FarmDatePickerField(
                value = businessDate,
                onValueChange = { businessDate = it },
                label = "Business date",
                maxDateEpochDay = com.dairyfarm.app.domain.FarmDates.parseOrNull(vm.farmToday())?.toEpochDay(),
            )
            PremiumTextField(value = qty, onValueChange = { qty = it }, label = "Quantity")
            Text("Unit", style = MaterialTheme.typography.labelMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs),
            ) {
                vm.units.forEach { u ->
                    FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u) })
                }
            }
            PremiumTextField(value = notes, onValueChange = { notes = it }, label = "Notes")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PremiumActionButton(
                text = "Save movement",
                onClick = {
                    vm.saveAdjust(
                        itemId = itemId,
                        movementType = movementType,
                        businessDate = businessDate,
                        entryQty = qty,
                        entryUnit = unit,
                        sign = sign,
                        notes = notes.takeIf { it.isNotBlank() },
                        onDone = onSaved,
                    )
                },
            )
            Spacer(Modifier.height(DairyFarmSpacing.sm))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryCategoriesScreen(
    onBack: () -> Unit,
    vm: InventoryCategoriesViewModel = hiltViewModel(),
) {
    val access by vm.access.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Categories") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            items(categories, key = { it.id }) { cat ->
                CategoryRow(cat)
            }
            if (access.canEdit) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                        PremiumTextField(value = newName, onValueChange = { newName = it }, label = "New category name")
                        PremiumActionButton(text = "Add category", onClick = {
                            vm.addCategory(newName)
                            newName = ""
                        })
                    }
                }
            }
            error?.let {
                item { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun CategoryRow(cat: InventoryCategoryEntity) {
    DairyFarmSurfaceCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(cat.name, style = MaterialTheme.typography.titleSmall)
            Text(
                cat.status,
                style = MaterialTheme.typography.labelSmall,
                color = DairyFarmColors.MutedText,
            )
        }
    }
}
