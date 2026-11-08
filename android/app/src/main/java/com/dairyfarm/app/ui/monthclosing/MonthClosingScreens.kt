package com.dairyfarm.app.ui.monthclosing

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.data.sync.ClosePreviewResponse
import com.dairyfarm.app.data.sync.MonthCloseSettingsDto
import com.dairyfarm.app.data.sync.MonthClosingRepository
import com.dairyfarm.app.data.sync.MonthDetailResponse
import com.dairyfarm.app.data.sync.MonthListItemDto
import com.dairyfarm.app.data.sync.MonthSnapshotDto
import com.dairyfarm.app.data.sync.MonthTotalsDto
import com.dairyfarm.app.data.sync.UpdateMonthCloseSettingsRequest
import com.dairyfarm.app.ui.components.DairyTextField
import com.dairyfarm.app.ui.components.PrimaryLoadingButton
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException

@HiltViewModel
class MonthClosingViewModel @Inject constructor(
    private val repo: MonthClosingRepository,
) : ViewModel() {
    private val _months = MutableStateFlow<List<MonthListItemDto>>(emptyList())
    val months: StateFlow<List<MonthListItemDto>> = _months
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    val isOwner: Boolean get() = repo.isOwner()

    fun refreshMonths() {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            try {
                _months.value = repo.listMonths().months
            } catch (e: Exception) {
                _error.value = e.message ?: "Failed to load months"
            } finally {
                _loading.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthClosingOverviewScreen(
    onBack: () -> Unit,
    onMonth: (String) -> Unit,
    onPreferences: () -> Unit,
    vm: MonthClosingViewModel = hiltViewModel(),
) {
    val months by vm.months.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshMonths() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Month Closing") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (vm.isOwner) {
                        IconButton(onClick = onPreferences) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Preferences")
                        }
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
                .padding(DairyFarmSpacing.lg),
        ) {
            Text(
                "Close accounting months to lock financial history. Only the farm Owner can close or reopen.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!vm.isOwner) {
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                Text(
                    "You can view closed months; closing requires Owner.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            error?.let {
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(DairyFarmSpacing.lg))
            months.forEach { m ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onMonth(m.yearMonth) }
                        .padding(vertical = DairyFarmSpacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(m.yearMonth, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (m.status == "CLOSED") {
                                "Closed · snapshot v${m.currentSnapshotVersion}"
                            } else {
                                "Open"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        m.status,
                        fontWeight = FontWeight.SemiBold,
                        color = if (m.status == "CLOSED") {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                HorizontalDivider()
            }
        }
    }
}

@HiltViewModel
class MonthDetailViewModel @Inject constructor(
    private val repo: MonthClosingRepository,
) : ViewModel() {
    private val _detail = MutableStateFlow<MonthDetailResponse?>(null)
    val detail: StateFlow<MonthDetailResponse?> = _detail
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    val isOwner: Boolean get() = repo.isOwner()

    fun load(yearMonth: String) {
        viewModelScope.launch {
            _error.value = null
            try {
                _detail.value = repo.getMonth(yearMonth)
            } catch (e: Exception) {
                _error.value = e.message ?: "Failed to load month"
            }
        }
    }

    fun reopen(yearMonth: String, reason: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                repo.reopen(yearMonth, reason)
                load(yearMonth)
                onDone()
            } catch (e: Exception) {
                _error.value = httpMessage(e)
            } finally {
                _busy.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthDetailScreen(
    yearMonth: String,
    onBack: () -> Unit,
    onPreview: () -> Unit,
    onSnapshots: () -> Unit,
    vm: MonthDetailViewModel = hiltViewModel(),
) {
    val detail by vm.detail.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var showReopen by remember { mutableStateOf(false) }
    var reopenReason by remember { mutableStateOf("") }
    LaunchedEffect(yearMonth) { vm.load(yearMonth) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(yearMonth) },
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
                .padding(DairyFarmSpacing.lg),
        ) {
            val d = detail
            if (d == null) {
                Text(error ?: "Loading…")
                return@Column
            }
            Text("Status: ${d.status}", style = MaterialTheme.typography.titleMedium)
            d.closedAt?.let { Text("Closed at $it", style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(DairyFarmSpacing.md))
            TotalsBlock("Live totals", d.liveTotals)
            Spacer(Modifier.height(DairyFarmSpacing.md))
            TextButton(onClick = onSnapshots) { Text("Snapshot history") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(DairyFarmSpacing.lg))
            if (vm.isOwner && d.status == "OPEN") {
                PrimaryLoadingButton(
                    text = "Close preview",
                    loading = false,
                    onClick = onPreview,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (vm.isOwner && d.status == "CLOSED") {
                PrimaryLoadingButton(
                    text = "Reopen month",
                    loading = busy,
                    onClick = { showReopen = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (d.events.isNotEmpty()) {
                Spacer(Modifier.height(DairyFarmSpacing.lg))
                Text("Close / reopen history", style = MaterialTheme.typography.titleMedium)
                d.events.forEach { e ->
                    Text(
                        "${e.action} · ${e.createdAt}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    e.reason?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(Modifier.padding(vertical = DairyFarmSpacing.xs))
                }
            }
        }
    }

    if (showReopen) {
        AlertDialog(
            onDismissRequest = { showReopen = false },
            title = { Text("Reopen $yearMonth") },
            text = {
                Column {
                    Text("Prior snapshots stay immutable. Enter a reason (required).")
                    Spacer(Modifier.height(DairyFarmSpacing.sm))
                    DairyTextField(
                        value = reopenReason,
                        onValueChange = { reopenReason = it },
                        label = "Reason",
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = reopenReason.trim().length >= 8 && !busy,
                    onClick = {
                        vm.reopen(yearMonth, reopenReason) { showReopen = false }
                    },
                ) { Text("Reopen") }
            },
            dismissButton = {
                TextButton(onClick = { showReopen = false }) { Text("Cancel") }
            },
        )
    }
}

@HiltViewModel
class ClosePreviewViewModel @Inject constructor(
    private val repo: MonthClosingRepository,
) : ViewModel() {
    private val _preview = MutableStateFlow<ClosePreviewResponse?>(null)
    val preview: StateFlow<ClosePreviewResponse?> = _preview
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _ackReady = MutableStateFlow(false)
    val ackReady: StateFlow<Boolean> = _ackReady
    private val _closeConfirmed = MutableStateFlow(false)
    /** True only after server returns a snapshot — never show success offline. */
    val closeConfirmed: StateFlow<Boolean> = _closeConfirmed

    fun load(yearMonth: String) {
        viewModelScope.launch {
            _error.value = null
            try {
                _preview.value = repo.preview(yearMonth)
            } catch (e: Exception) {
                _error.value = httpMessage(e)
            }
        }
    }

    fun ackDevice(yearMonth: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                val ack = repo.acknowledgeThisDevice(yearMonth)
                _ackReady.value = ack.ready
                _preview.value = repo.preview(yearMonth)
                if (!ack.ready) {
                    _error.value =
                        "This device still has ${ack.pendingOpsCount} pending/attention operations. Sync first."
                }
            } catch (e: Exception) {
                _error.value = httpMessage(e)
            } finally {
                _busy.value = false
            }
        }
    }

    fun close(
        yearMonth: String,
        override: Boolean,
        reason: String?,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            _closeConfirmed.value = false
            try {
                repo.close(yearMonth, overrideMissingAcks = override, overrideReason = reason)
                _closeConfirmed.value = true
                onDone()
            } catch (e: Exception) {
                _error.value = httpMessage(e)
            } finally {
                _busy.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClosePreviewScreen(
    yearMonth: String,
    onBack: () -> Unit,
    onClosed: () -> Unit,
    vm: ClosePreviewViewModel = hiltViewModel(),
) {
    val preview by vm.preview.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var overrideAcks by remember { mutableStateOf(false) }
    var overrideReason by remember { mutableStateOf("") }
    var confirmClose by remember { mutableStateOf(false) }
    LaunchedEffect(yearMonth) { vm.load(yearMonth) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Close preview") },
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
                .padding(DairyFarmSpacing.lg),
        ) {
            val p = preview
            if (p == null) {
                Text(error ?: "Loading preview from server…")
                return@Column
            }
            Text("Month $yearMonth", style = MaterialTheme.typography.titleLarge)
            Text("Timezone ${p.timezone} · today ${p.today}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(DairyFarmSpacing.md))
            TotalsBlock("Month-end totals", p.totals)
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Text(
                "Sales ${p.recordCounts.milkSales} · Payments ${p.recordCounts.customerPayments} · Expenses ${p.recordCounts.expenses}",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(DairyFarmSpacing.lg))
            Text("Pending sync & conflicts", style = MaterialTheme.typography.titleMedium)
            Text(
                p.policy?.get("disclosure")?.toString()
                    ?: "Server cannot see offline queues on disconnected devices.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            if (p.sync.knownActiveDevices.isEmpty()) {
                Text("No recently seen devices registered.", style = MaterialTheme.typography.bodyMedium)
            } else {
                p.sync.knownActiveDevices.forEach { d ->
                    Text(
                        "${d.label ?: d.deviceId.take(8)} · ${if (d.ready) "Ready" else "Not ready"}" +
                            (d.pendingOpsCount?.let { " · pending $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (p.sync.blockingDevices.isNotEmpty()) {
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                Text(
                    "${p.sync.blockingDevices.size} device(s) block closing until they sync/ack.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
            PrimaryLoadingButton(
                text = "Acknowledge this device",
                loading = busy,
                onClick = { vm.ackDevice(yearMonth) },
                modifier = Modifier.fillMaxWidth(),
            )
            p.warnings.forEach { w ->
                Spacer(Modifier.height(DairyFarmSpacing.xs))
                Text("• $w", style = MaterialTheme.typography.bodySmall)
            }
            if (!p.canCloseWithoutOverride) {
                Spacer(Modifier.height(DairyFarmSpacing.md))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = overrideAcks, onCheckedChange = { overrideAcks = it })
                    Text("Owner override missing acknowledgments (audited)")
                }
                if (overrideAcks) {
                    DairyTextField(
                        value = overrideReason,
                        onValueChange = { overrideReason = it },
                        label = "Override reason",
                    )
                }
            }
            error?.let {
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(DairyFarmSpacing.lg))
            PrimaryLoadingButton(
                text = "Close month",
                loading = busy,
                onClick = { confirmClose = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = p.canCloseWithoutOverride || (overrideAcks && overrideReason.trim().length >= 8),
            )
        }
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Confirm close $yearMonth") },
            text = {
                Text(
                    "Financial writes for this month will be rejected until reopened. " +
                        "Success is only confirmed after the server returns a snapshot.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClose = false
                        vm.close(
                            yearMonth,
                            override = overrideAcks && !(preview?.canCloseWithoutOverride ?: false),
                            reason = overrideReason.takeIf { overrideAcks },
                            onDone = onClosed,
                        )
                    },
                ) { Text("Close") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClose = false }) { Text("Cancel") }
            },
        )
    }
}

@HiltViewModel
class SnapshotHistoryViewModel @Inject constructor(
    private val repo: MonthClosingRepository,
) : ViewModel() {
    private val _snaps = MutableStateFlow<List<MonthSnapshotDto>>(emptyList())
    val snaps: StateFlow<List<MonthSnapshotDto>> = _snaps
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun load(yearMonth: String) {
        viewModelScope.launch {
            try {
                _snaps.value = repo.snapshots(yearMonth)
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnapshotHistoryScreen(
    yearMonth: String,
    onBack: () -> Unit,
    vm: SnapshotHistoryViewModel = hiltViewModel(),
) {
    val snaps by vm.snaps.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    LaunchedEffect(yearMonth) { vm.load(yearMonth) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Snapshots · $yearMonth") },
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
                .padding(DairyFarmSpacing.lg),
        ) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (snaps.isEmpty()) {
                Text("No snapshots yet.")
            }
            snaps.forEach { s ->
                Text(
                    "Version ${s.snapshotVersion} · ${s.closureMode} · ${s.closedAt}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text("Revenue ${DisplayFormat.moneyRs(s.billedRevenue)} · Profit ${DisplayFormat.moneyRs(s.operatingProfit)}")
                Text(
                    "Receivables ${DisplayFormat.moneyRs(s.outstandingReceivables)} · Litres sold ${DisplayFormat.volumeLitres(s.litresSold)}",
                )
                HorizontalDivider(Modifier.padding(vertical = DairyFarmSpacing.sm))
            }
        }
    }
}

@HiltViewModel
class ClosingPrefsViewModel @Inject constructor(
    private val repo: MonthClosingRepository,
) : ViewModel() {
    private val _settings = MutableStateFlow<MonthCloseSettingsDto?>(null)
    val settings: StateFlow<MonthCloseSettingsDto?> = _settings
    private val _notes = MutableStateFlow<List<String>>(emptyList())
    val notes: StateFlow<List<String>> = _notes
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    fun load() {
        viewModelScope.launch {
            try {
                val r = repo.getSettings()
                _settings.value = r.settings
                _notes.value = r.notes
            } catch (e: Exception) {
                _error.value = httpMessage(e)
            }
        }
    }

    fun save(auto: Boolean, grace: Int, requireAcks: Boolean) {
        viewModelScope.launch {
            _busy.value = true
            try {
                val r = repo.updateSettings(
                    UpdateMonthCloseSettingsRequest(
                        autoCloseEnabled = auto,
                        graceDays = grace,
                        requireDeviceAcks = requireAcks,
                    ),
                )
                _settings.value = r.settings
                _notes.value = r.notes
            } catch (e: Exception) {
                _error.value = httpMessage(e)
            } finally {
                _busy.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClosingPreferencesScreen(
    onBack: () -> Unit,
    vm: ClosingPrefsViewModel = hiltViewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var auto by remember { mutableStateOf(false) }
    var grace by remember { mutableStateOf("3") }
    var requireAcks by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(settings) {
        settings?.let {
            auto = it.autoCloseEnabled
            grace = it.graceDays.toString()
            requireAcks = it.requireDeviceAcks
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Closing preferences") },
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
                .padding(DairyFarmSpacing.lg),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Automatic month closing")
                Switch(checked = auto, onCheckedChange = { auto = it })
            }
            Text(
                "Default OFF. When enabled, call process-auto-close from an external cron; the app does not run a background scheduler.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(DairyFarmSpacing.md))
            DairyTextField(
                value = grace,
                onValueChange = { grace = it.filter { c -> c.isDigit() }.take(2) },
                label = "Grace days after month end",
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Require device acknowledgments")
                Switch(checked = requireAcks, onCheckedChange = { requireAcks = it })
            }
            notes.forEach {
                Text("• $it", style = MaterialTheme.typography.bodySmall)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(DairyFarmSpacing.lg))
            PrimaryLoadingButton(
                text = "Save",
                loading = busy,
                onClick = {
                    vm.save(auto, grace.toIntOrNull() ?: 3, requireAcks)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TotalsBlock(title: String, totals: MonthTotalsDto?) {
    if (totals == null) return
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text("Billed revenue: ${DisplayFormat.moneyRs(totals.billedRevenue)}")
    Text("Payments collected: ${DisplayFormat.moneyRs(totals.paymentsCollected)}")
    Text("Operating expenses: ${DisplayFormat.moneyRs(totals.operatingExpenses)}")
    Text("Operating profit: ${DisplayFormat.moneyRs(totals.operatingProfit)}")
    Text(
        "Litres sold / produced: ${DisplayFormat.volumeLitres(totals.litresSold)} / ${DisplayFormat.volumeLitres(totals.litresProduced)}",
    )
    Text("Outstanding receivables: ${DisplayFormat.moneyRs(totals.outstandingReceivables)}")
    totals.costPerLitreSold?.let { Text("Cost / L sold: ${DisplayFormat.moneyRs(it)}") }
    totals.costPerLitreProduced?.let { Text("Cost / L produced: ${DisplayFormat.moneyRs(it)}") }
}

private fun httpMessage(e: Exception): String {
    if (e is HttpException) {
        val body = e.response()?.errorBody()?.string()
        return body?.takeIf { it.isNotBlank() } ?: (e.message() ?: "Request failed")
    }
    return e.message ?: "Request failed"
}
