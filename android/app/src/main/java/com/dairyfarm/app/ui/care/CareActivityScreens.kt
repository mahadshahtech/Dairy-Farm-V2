package com.dairyfarm.app.ui.care

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.entity.CareActivityEntity
import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.sync.CareActivityLineInput
import com.dairyfarm.app.data.sync.CareActivityRepository
import com.dairyfarm.app.data.sync.CattleRepository
import com.dairyfarm.app.data.sync.InsufficientStockException
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.app.ui.components.PrimaryLoadingButton
import com.dairyfarm.core.designsystem.PremiumTextField
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.StatusBadge
import com.dairyfarm.core.designsystem.StatusTone
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CareLineDraft(
    val itemId: String,
    val entryQty: String,
    val entryUnit: String,
    val dosageNote: String = "",
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CareActivityViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val careActivityRepository: CareActivityRepository,
    private val cattleRepository: CattleRepository,
) : ViewModel() {
    private val farmId get() = authRepository.session.value?.farm?.id

    val employeeName: String
        get() = authRepository.session.value?.user?.fullName.orEmpty()

    val farmTimezone: String?
        get() = authRepository.session.value?.farm?.timezone

    fun farmToday(): String =
        com.dairyfarm.app.domain.FarmDates.today(farmTimezone)

    private val _activityType = MutableStateFlow("FEED")
    val activityType: StateFlow<String> = _activityType

    private val _inventoryItems = MutableStateFlow<List<InventoryItemEntity>>(emptyList())
    val inventoryItems: StateFlow<List<InventoryItemEntity>> = _inventoryItems

    val cattle: StateFlow<List<CattleEntity>> = flow {
        val fid = farmId
        if (fid == null) emit(emptyList()) else emit(cattleRepository.listCattle(fid))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentActivities: StateFlow<List<CareActivityEntity>> = flow {
        val fid = farmId
        if (fid == null) emit(emptyList()) else emitAll(careActivityRepository.observeRecent(fid))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved

    init {
        viewModelScope.launch {
            _activityType.collect { type -> reloadItems(type) }
        }
    }

    private suspend fun reloadItems(type: String) {
        val fid = farmId ?: return
        _inventoryItems.value = careActivityRepository.listItemsForActivityType(fid, type)
    }

    fun setActivityType(type: String) {
        _activityType.value = type
    }

    fun canSaveFeed() = hasPerm("feedEdit")
    fun canSaveMedication() = hasPerm("healthEdit")

    private fun hasPerm(key: String): Boolean {
        val s = authRepository.session.value ?: return false
        if (s.membership.role == "OWNER") return true
        return s.membership.permissions?.get(key) == true
    }

    fun save(
        businessDate: String,
        businessTime: String,
        notes: String,
        selectedCattleIds: Set<String>,
        lineDrafts: List<CareLineDraft>,
    ) {
        val fid = farmId ?: return
        val type = _activityType.value
        if (type == "FEED" && !canSaveFeed()) {
            _error.value = "Missing feedEdit permission"
            return
        }
        if (type == "MEDICATION" && !canSaveMedication()) {
            _error.value = "Missing healthEdit permission"
            return
        }
        if (selectedCattleIds.isEmpty()) {
            _error.value = "Select at least one animal"
            return
        }
        if (lineDrafts.isEmpty()) {
            _error.value = "Add at least one stock line"
            return
        }
        val businessAtIso = businessTime.trim().takeIf { it.isNotBlank() }?.let { time ->
            runCatching {
                val lt = LocalTime.parse(time.trim())
                val ld = LocalDate.parse(businessDate.trim())
                ld.atTime(lt).atZone(com.dairyfarm.app.domain.FarmDates.zoneId(farmTimezone))
                    .toInstant()
                    .toString()
            }.getOrNull()
        }
        val expanded = buildList {
            var sort = 0
            for (cattleId in selectedCattleIds) {
                for (draft in lineDrafts) {
                    add(
                        CareActivityLineInput(
                            cattleId = cattleId,
                            itemId = draft.itemId,
                            entryQty = draft.entryQty,
                            entryUnit = draft.entryUnit,
                            dosageNote = draft.dosageNote.ifBlank { null },
                            sortOrder = sort++,
                        ),
                    )
                }
            }
        }
        viewModelScope.launch {
            try {
                val activityId = UUID.randomUUID().toString()
                val userId = authRepository.session.value?.user?.id
                if (type == "FEED") {
                    careActivityRepository.createFeed(
                        activityId, fid, businessDate, businessAtIso, notes.ifBlank { null },
                        expanded, userId,
                    )
                } else {
                    careActivityRepository.createMedication(
                        activityId, fid, businessDate, businessAtIso, notes.ifBlank { null },
                        expanded, userId,
                    )
                }
                _saved.value = true
                _error.value = null
            } catch (_: InsufficientStockException) {
                _error.value = "Not enough on-hand stock for one or more items"
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not save activity"
            }
        }
    }

    fun voidActivity(activityId: String) {
        val fid = farmId ?: return
        viewModelScope.launch {
            careActivityRepository.voidActivity(fid, activityId)
        }
    }
}

private fun syncTone(state: LocalSyncState): StatusTone = when (state) {
    LocalSyncState.SYNCED -> StatusTone.Positive
    LocalSyncState.NEEDS_ATTENTION -> StatusTone.Danger
    else -> StatusTone.Warning
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CareActivityFormScreen(onBack: () -> Unit, vm: CareActivityViewModel = hiltViewModel()) {
    val activityType by vm.activityType.collectAsStateWithLifecycle()
    val cattle by vm.cattle.collectAsStateWithLifecycle()
    val items by vm.inventoryItems.collectAsStateWithLifecycle()
    val recent by vm.recentActivities.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()

    var date by remember { mutableStateOf(vm.farmToday()) }
    var time by remember {
        mutableStateOf(
            java.time.LocalTime.now(
                com.dairyfarm.app.domain.FarmDates.zoneId(vm.farmTimezone),
            ).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
        )
    }
    var notes by remember { mutableStateOf("") }
    val selectedCattle = remember { mutableStateListOf<String>() }
    val lineDrafts = remember { mutableStateListOf<CareLineDraft>() }
    var draftItemId by remember { mutableStateOf("") }
    var draftQty by remember { mutableStateOf("") }
    var draftUnit by remember { mutableStateOf("kg") }
    var draftDosage by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Stock feed / medication") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            item {
                SectionHeader(
                    title = "Care activity",
                    subtitle = "Deducts inventory when saved; syncs as one activity (consumption is server-side).",
                )
            }
            item {
                DairyFarmSurfaceCard {
                    Column(Modifier.padding(DairyFarmSpacing.md), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DairyFarmSectionLabel("Type")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = activityType == "FEED",
                                onClick = { vm.setActivityType("FEED") },
                                label = { Text("Feed") },
                                enabled = vm.canSaveFeed(),
                            )
                            FilterChip(
                                selected = activityType == "MEDICATION",
                                onClick = { vm.setActivityType("MEDICATION") },
                                label = { Text("Medication") },
                                enabled = vm.canSaveMedication(),
                            )
                        }
                        com.dairyfarm.core.designsystem.FarmDatePickerField(
                            value = date,
                            onValueChange = { date = it },
                            label = "Activity date",
                            maxDateEpochDay = com.dairyfarm.app.domain.FarmDates
                                .parseOrNull(vm.farmToday())
                                ?.toEpochDay(),
                            supportingText = "Occurred on farm · recorded time is set automatically below",
                        )
                        PremiumTextField(value = time, onValueChange = { time = it }, label = "Activity time (HH:mm)")
                        PremiumTextField(
                            value = vm.employeeName,
                            onValueChange = {},
                            label = "Recorded by",
                            enabled = false,
                        )
                        Text(
                            "System created/updated timestamps are not editable.",
                            style = MaterialTheme.typography.labelSmall,
                            color = com.dairyfarm.core.designsystem.DairyFarmColors.MutedText,
                        )
                        PremiumTextField(value = notes, onValueChange = { notes = it }, label = "Notes")
                    }
                }
            }
            item {
                DairyFarmSurfaceCard {
                    Column(Modifier.padding(DairyFarmSpacing.md), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DairyFarmSectionLabel("Animals")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            cattle.filter { it.status == "ACTIVE" }.forEach { c ->
                                FilterChip(
                                    selected = c.id in selectedCattle,
                                    onClick = {
                                        if (c.id in selectedCattle) selectedCattle.remove(c.id)
                                        else selectedCattle.add(c.id)
                                    },
                                    label = { Text(c.tag.ifBlank { c.name.orEmpty() }) },
                                )
                            }
                        }
                    }
                }
            }
            item {
                DairyFarmSurfaceCard {
                    Column(Modifier.padding(DairyFarmSpacing.md), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DairyFarmSectionLabel("Stock lines")
                        if (items.isEmpty()) {
                            Text(
                                "No matching inventory items — add items under Inventory.",
                                color = DairyFarmColors.MutedText,
                            )
                        }
                        items.forEach { item ->
                            Text(
                                "${item.name} · ${item.id.take(8)}… (${item.baseUnit})",
                                style = MaterialTheme.typography.bodySmall,
                                color = DairyFarmColors.MutedText,
                            )
                        }
                        PremiumTextField(
                            value = draftItemId,
                            onValueChange = { draftItemId = it },
                            label = "Item ID",
                        )
                        PremiumTextField(value = draftQty, onValueChange = { draftQty = it }, label = "Qty per animal")
                        PremiumTextField(value = draftUnit, onValueChange = { draftUnit = it }, label = "Unit")
                        if (activityType == "MEDICATION") {
                            PremiumTextField(value = draftDosage, onValueChange = { draftDosage = it }, label = "Dosage note")
                        }
                        TextButton(
                            onClick = {
                                if (draftItemId.isNotBlank() && draftQty.isNotBlank()) {
                                    lineDrafts.add(
                                        CareLineDraft(draftItemId.trim(), draftQty.trim(), draftUnit.trim(), draftDosage),
                                    )
                                    draftQty = ""
                                    draftDosage = ""
                                }
                            },
                        ) { Text("Add line") }
                        lineDrafts.forEachIndexed { idx, line ->
                            val itemName = items.find { it.id == line.itemId }?.name ?: line.itemId
                            val totalAnimals = selectedCattle.size.coerceAtLeast(1)
                            Text(
                                "$itemName · ${com.dairyfarm.app.domain.DisplayFormat.volumeLitres(line.entryQty, line.entryUnit)} × $totalAnimals animals",
                            )
                            TextButton(onClick = { lineDrafts.removeAt(idx) }) { Text("Remove") }
                        }
                    }
                }
            }
            item {
                PrimaryLoadingButton(
                    text = "Save activity",
                    loading = false,
                    enabled = (activityType == "FEED" && vm.canSaveFeed()) ||
                        (activityType == "MEDICATION" && vm.canSaveMedication()),
                    onClick = {
                        vm.save(date, time, notes, selectedCattle.toSet(), lineDrafts.toList())
                    },
                )
                if (error != null) {
                    Text(error!!, color = DairyFarmColors.ExpenseCoral, style = MaterialTheme.typography.bodySmall)
                }
                if (saved) {
                    Text("Saved offline — will sync when online.", color = DairyFarmColors.SuccessGreen)
                }
            }
            item {
                SectionHeader(title = "Recent activities", subtitle = "Void to reverse local stock and enqueue delete.")
            }
            if (recent.isEmpty()) {
                item {
                    EmptyState(title = "No activities yet", message = "Saved feed and medication stock use will appear here.")
                }
            } else {
                items(recent, key = { it.id }) { activity ->
                    DairyFarmSurfaceCard {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(DairyFarmSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text("${activity.activityType} · ${activity.businessDate}")
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                StatusBadge(
                                    text = activity.syncState.name.replace('_', ' '),
                                    tone = syncTone(activity.syncState),
                                )
                                if (!activity.voided) {
                                    TextButton(onClick = { vm.voidActivity(activity.id) }) {
                                        Text("Void")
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
