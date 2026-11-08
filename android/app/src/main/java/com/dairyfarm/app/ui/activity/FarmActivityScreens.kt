package com.dairyfarm.app.ui.activity

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.sync.FarmActivityRepository
import com.dairyfarm.app.data.sync.FarmDailySummaryLocal
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.domain.FarmActivityDisplay
import com.dairyfarm.app.domain.FarmActivityDisplayStatus
import com.dairyfarm.app.domain.FarmActivityKind
import com.dairyfarm.app.domain.FarmActivityRow
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.core.designsystem.PremiumTextField
import com.dairyfarm.core.designsystem.SearchField
import com.dairyfarm.core.designsystem.SectionHeader
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class FarmActivityViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val repository: FarmActivityRepository,
) : ViewModel() {
    private val farmId get() = authRepository.session.value?.farm?.id
    private val timezone: String
        get() = authRepository.session.value?.farm?.timezone?.takeIf { it.isNotBlank() } ?: "Asia/Karachi"

    private data class Filters(
        val query: String = "",
        val fromDate: String = "",
        val toDate: String = "",
        val kind: FarmActivityKind? = null,
        val status: FarmActivityDisplayStatus? = null,
        val cattleId: String? = null,
    )

    private val _rows = MutableStateFlow<List<FarmActivityRow>>(emptyList())
    private val _filters = MutableStateFlow(Filters())
    private val _loading = MutableStateFlow(false)
    private val _summaryDate = MutableStateFlow(LocalDate.now().toString())

    val query: StateFlow<String> = _filters.map { it.query }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")
    val fromDate: StateFlow<String> = _filters.map { it.fromDate }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")
    val toDate: StateFlow<String> = _filters.map { it.toDate }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")
    val kind: StateFlow<FarmActivityKind?> = _filters.map { it.kind }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val status: StateFlow<FarmActivityDisplayStatus?> = _filters.map { it.status }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val loading: StateFlow<Boolean> = _loading
    val summaryDate: StateFlow<String> = _summaryDate

    val filtered: StateFlow<List<FarmActivityRow>> = combine(_rows, _filters) { rows, f ->
        FarmActivityDisplay.filterRows(
            rows = rows,
            query = f.query,
            kind = f.kind,
            status = f.status,
            cattleId = f.cattleId,
            fromDate = f.fromDate,
            toDate = f.toDate,
            employeeUserId = null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val dailySummary: StateFlow<FarmDailySummaryLocal?> = combine(_rows, _summaryDate) { rows, date ->
        repository.dailySummaryFromRows(date, rows)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setCattleFilter(cattleId: String?) {
        _filters.value = _filters.value.copy(cattleId = cattleId)
    }

    fun setQuery(value: String) {
        _filters.value = _filters.value.copy(query = value)
    }

    fun setFromDate(value: String) {
        _filters.value = _filters.value.copy(fromDate = value)
    }

    fun setToDate(value: String) {
        _filters.value = _filters.value.copy(toDate = value)
    }

    fun setKind(value: FarmActivityKind?) {
        _filters.value = _filters.value.copy(kind = value)
    }

    fun setStatus(value: FarmActivityDisplayStatus?) {
        _filters.value = _filters.value.copy(status = value)
    }

    fun setSummaryDate(value: String) {
        _summaryDate.value = value
    }

    fun refresh() {
        val fid = farmId ?: return
        viewModelScope.launch {
            _loading.value = true
            val f = _filters.value
            _rows.value = runCatching {
                repository.refreshFromServer(
                    farmId = fid,
                    fromDate = f.fromDate.ifBlank { null },
                    toDate = f.toDate.ifBlank { null },
                    cattleId = f.cattleId,
                )
            }.getOrElse {
                repository.loadLocalActivities(fid)
            }
            _loading.value = false
        }
    }

    fun formatOccurred(row: FarmActivityRow): String {
        val iso = row.occurredAtIso
        if (!iso.isNullOrBlank()) {
            return formatInstant(iso)
        }
        return "${row.occurredDate} ($timezone)"
    }

    fun formatRecorded(row: FarmActivityRow): String {
        if (row.createdAtMillis <= 0L) return "—"
        return try {
            val z = ZoneId.of(timezone)
            Instant.ofEpochMilli(row.createdAtMillis).atZone(z)
                .format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm"))
        } catch (_: Exception) {
            Instant.ofEpochMilli(row.createdAtMillis).toString()
        }
    }

    private fun formatInstant(iso: String): String = try {
        val z = ZoneId.of(timezone)
        Instant.parse(iso).atZone(z).format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm"))
    } catch (_: Exception) {
        iso
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FarmActivityScreen(
    onBack: () -> Unit,
    cattleId: String? = null,
    cattleTitle: String? = null,
    vm: FarmActivityViewModel = hiltViewModel(),
) {
    val rows by vm.filtered.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val fromDate by vm.fromDate.collectAsStateWithLifecycle()
    val toDate by vm.toDate.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val summary by vm.dailySummary.collectAsStateWithLifecycle()
    val summaryDate by vm.summaryDate.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<FarmActivityRow?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(cattleId) {
        vm.setCattleFilter(cattleId)
        vm.refresh()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (cattleId != null) {
                            "Activity · ${cattleTitle ?: "Cattle"}"
                        } else {
                            "Farm activity"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            item {
                SectionHeader(
                    title = if (cattleId != null) "Cattle timeline" else "Farm activity",
                    subtitle = "Occurred time vs recorded time · farm timezone",
                )
            }
            item {
                SearchField(
                    value = query,
                    onValueChange = vm::setQuery,
                    placeholder = "Search cattle, item, employee…",
                )
            }
            item {
                PremiumTextField(
                    value = fromDate,
                    onValueChange = vm::setFromDate,
                    label = "From date (YYYY-MM-DD)",
                )
                Spacer(Modifier.height(DairyFarmSpacing.xs))
                PremiumTextField(
                    value = toDate,
                    onValueChange = vm::setToDate,
                    label = "To date (YYYY-MM-DD)",
                )
            }
            item {
                Text("Type", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
                Spacer(Modifier.height(DairyFarmSpacing.xxs))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                    FilterChip(
                        selected = kind == null,
                        onClick = { vm.setKind(null) },
                        label = { Text("All") },
                    )
                    FarmActivityKind.entries.forEach { k ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { vm.setKind(if (kind == k) null else k) },
                            label = { Text(FarmActivityDisplay.kindLabel(k)) },
                        )
                    }
                }
            }
            item {
                Text("Status", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
                Spacer(Modifier.height(DairyFarmSpacing.xxs))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                    FilterChip(
                        selected = status == null,
                        onClick = { vm.setStatus(null) },
                        label = { Text("All") },
                    )
                    FarmActivityDisplayStatus.entries.forEach { s ->
                        FilterChip(
                            selected = status == s,
                            onClick = { vm.setStatus(if (status == s) null else s) },
                            label = { Text(FarmActivityDisplay.statusLabel(s)) },
                        )
                    }
                }
            }
            if (cattleId == null) {
                item {
                    DairyFarmSurfaceCard {
                        Text("Daily summary", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(DairyFarmSpacing.xs))
                        PremiumTextField(
                            value = summaryDate,
                            onValueChange = vm::setSummaryDate,
                            label = "Summary date",
                        )
                        Spacer(Modifier.height(DairyFarmSpacing.xs))
                        val s = summary
                        if (s == null || s.totalCount == 0) {
                            Text(
                                "No activity on this date.",
                                style = MaterialTheme.typography.bodySmall,
                                color = DairyFarmColors.MutedText,
                            )
                        } else {
                            Text(
                                "${s.totalCount} events · feed lines ${s.feedLines} · medication ${s.medicationLines}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            s.feedQtyNotes.forEach {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
                            }
                            s.medicationQtyNotes.forEach {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
                            }
                        }
                    }
                }
            }
            if (rows.isEmpty()) {
                item {
                    EmptyState(
                        title = "No activities yet",
                        message = "Feed, medication, health, breeding, milk, and stock movements appear here.",
                    )
                }
            } else {
                items(rows, key = { it.id }) { row ->
                    ActivityRowCard(
                        row = row,
                        occurredLabel = vm.formatOccurred(row),
                        recordedLabel = vm.formatRecorded(row),
                        onClick = { selected = row },
                    )
                }
            }
            item { Spacer(Modifier.height(DairyFarmSpacing.lg)) }
        }
    }

    val detail = selected
    if (detail != null) {
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = sheetState,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(DairyFarmSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
            ) {
                Text(detail.title, style = MaterialTheme.typography.titleMedium)
                Text(detail.summary, style = MaterialTheme.typography.bodyMedium)
                DetailLine("Status", FarmActivityDisplay.statusLabel(detail.status))
                DetailLine("Occurred", vm.formatOccurred(detail))
                DetailLine("Recorded", vm.formatRecorded(detail))
                DetailLine("Employee", detail.createdByName ?: "—")
                if (detail.itemName != null) DetailLine("Inventory item", detail.itemName!!)
                if (detail.quantity != null) {
                    val qtyLabel = DisplayFormat.volumeLitres(detail.quantity, detail.unit ?: "")
                    DetailLine("Quantity", qtyLabel)
                }
                if (detail.qtyBase != null) {
                    DetailLine("Stock (base)", DisplayFormat.volume(detail.qtyBase))
                }
                if (detail.dosageNote != null) DetailLine("Dosage note", detail.dosageNote!!)
                if (detail.notes != null) DetailLine("Notes", detail.notes!!)
                Text(
                    "System timestamps cannot be edited.",
                    style = MaterialTheme.typography.labelSmall,
                    color = DairyFarmColors.MutedText,
                )
                Spacer(Modifier.height(DairyFarmSpacing.md))
            }
        }
    }
}

@Composable
private fun ActivityRowCard(
    row: FarmActivityRow,
    occurredLabel: String,
    recordedLabel: String,
    onClick: () -> Unit,
) {
    DairyFarmSurfaceCard(modifier = Modifier.clickable(onClick = onClick)) {
        Text(row.title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(DairyFarmSpacing.xxs))
        Text(row.summary, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(DairyFarmSpacing.xxs))
        Text(
            "Occurred $occurredLabel",
            style = MaterialTheme.typography.bodySmall,
            color = DairyFarmColors.MutedText,
        )
        Text(
            "Recorded $recordedLabel · ${row.createdByName ?: "Employee —"}",
            style = MaterialTheme.typography.bodySmall,
            color = DairyFarmColors.MutedText,
        )
        Text(
            FarmActivityDisplay.statusLabel(row.status),
            style = MaterialTheme.typography.labelMedium,
            color = when (row.status) {
                FarmActivityDisplayStatus.NEEDS_ATTENTION, FarmActivityDisplayStatus.VOIDED ->
                    MaterialTheme.colorScheme.error
                FarmActivityDisplayStatus.PENDING -> DairyFarmColors.MutedText
                FarmActivityDisplayStatus.SYNCED -> MaterialTheme.colorScheme.primary
            },
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
