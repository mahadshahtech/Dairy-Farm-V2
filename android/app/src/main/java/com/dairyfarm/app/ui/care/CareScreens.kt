package com.dairyfarm.app.ui.care

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.local.entity.BreedingEventEntity
import com.dairyfarm.app.data.local.entity.FeedConsumptionEntity
import com.dairyfarm.app.data.local.entity.FeedTypeEntity
import com.dairyfarm.app.data.local.entity.HealthEventEntity
import com.dairyfarm.app.data.sync.CareRepository
import com.dairyfarm.app.data.sync.CattleRepository
import com.dairyfarm.app.domain.AlertCalculator
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.domain.AlertPrefs
import com.dairyfarm.app.domain.LocalAlert
import com.dairyfarm.app.notifications.AlertNotifier
import com.dairyfarm.app.ui.components.PrimaryLoadingButton
import com.dairyfarm.core.designsystem.ColorfulIconTile
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.core.designsystem.ErrorState
import com.dairyfarm.core.designsystem.ModuleNavCard
import com.dairyfarm.core.designsystem.PremiumTextField
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.StatusBadge
import com.dairyfarm.core.designsystem.StatusTone
import com.dairyfarm.core.designsystem.SuccessFeedback
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CareViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val careRepository: CareRepository,
    private val cattleRepository: CattleRepository,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    private val farmId get() = authRepository.session.value?.farm?.id

    val feedTypes: StateFlow<List<FeedTypeEntity>> = flow {
        val fid = farmId
        if (fid == null) emit(emptyList()) else emitAll(careRepository.observeFeedTypes(fid))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val consumptions: StateFlow<List<FeedConsumptionEntity>> = flow {
        val fid = farmId
        if (fid == null) emit(emptyList()) else emitAll(careRepository.observeFeedConsumptions(fid))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val healthCattle = MutableStateFlow<String?>(null)
    val healthEvents: StateFlow<List<HealthEventEntity>> = healthCattle.flatMapLatest { cid ->
        val fid = farmId ?: return@flatMapLatest flowOf(emptyList())
        careRepository.observeHealth(fid, cid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val breedingCattle = MutableStateFlow<String?>(null)
    val breedingEvents: StateFlow<List<BreedingEventEntity>> = breedingCattle.flatMapLatest { cid ->
        val fid = farmId ?: return@flatMapLatest flowOf(emptyList())
        careRepository.observeBreeding(fid, cid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _alerts = MutableStateFlow<List<LocalAlert>>(emptyList())
    val alerts: StateFlow<List<LocalAlert>> = _alerts
    private val _alertPrefs = MutableStateFlow(AlertPrefs())
    val alertPrefs: StateFlow<AlertPrefs> = _alertPrefs
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved

    fun canEditFeed() = flag("feedEdit")
    fun canEditHealth() = flag("healthEdit")
    fun canEditBreeding() = flag("breedingEdit")
    fun canEditAlertPrefs(): Boolean {
        val s = authRepository.session.value ?: return false
        return s.membership.role == "OWNER" || s.membership.role == "MANAGER"
    }

    fun setHealthCattleFilter(cattleId: String?) {
        healthCattle.value = cattleId
    }

    fun setBreedingCattleFilter(cattleId: String?) {
        breedingCattle.value = cattleId
    }

    private fun flag(key: String): Boolean {
        val s = authRepository.session.value ?: return false
        if (s.membership.role == "OWNER") return true
        return s.membership.permissions?.get(key) == true
    }

    fun loadAlerts() {
        val fid = farmId ?: return
        viewModelScope.launch {
            _alertPrefs.value = careRepository.cachedAlertPrefs(fid)
            val local = careRepository.localAlerts(fid)
            val remote = careRepository.fetchRemoteAlerts()?.let { payload ->
                (payload["alerts"] as? List<*>).orEmpty().mapNotNull { raw ->
                    val m = raw as? Map<*, *> ?: return@mapNotNull null
                    LocalAlert(
                        alertKey = m["alertKey"] as? String ?: return@mapNotNull null,
                        type = m["type"] as? String ?: "",
                        severity = m["severity"] as? String ?: "INFO",
                        title = m["title"] as? String ?: "",
                        message = m["message"] as? String ?: "",
                        dueDate = m["dueDate"] as? String,
                        cattleId = m["cattleId"] as? String,
                        cattleTag = m["cattleTag"] as? String,
                        actionLabel = m["actionLabel"] as? String ?: "Open",
                        status = m["status"] as? String ?: "UNREAD",
                    )
                }
            }.orEmpty()
            // Offline-first: union by alertKey so remote production alerts do not wipe local care alerts.
            val merged = LinkedHashMap<String, LocalAlert>()
            remote.forEach { merged[it.alertKey] = it }
            local.forEach { merged[it.alertKey] = it }
            _alerts.value = merged.values.toList()
            AlertNotifier.notifyUrgent(appContext, _alerts.value)
        }
    }

    fun loadAlertPrefs() {
        val fid = farmId ?: return
        viewModelScope.launch {
            _alertPrefs.value = careRepository.loadAlertPrefs(fid)
        }
    }

    fun saveAlertPrefs(
        gestationDays: Int,
        pregnancyCheckDays: Int,
        heatCycleDays: Int,
        vaccinationLeadDays: Int,
        calvingLeadDays: Int,
        productionDropPercent: Int,
        alertsEnabled: Boolean,
    ) {
        val fid = farmId ?: return
        if (!canEditAlertPrefs()) {
            _error.value = "Only Owner/Manager may change alert preferences"
            return
        }
        viewModelScope.launch {
            _alertPrefs.value = careRepository.saveAlertPrefs(
                farmId = fid,
                gestationDays = gestationDays,
                pregnancyCheckDays = pregnancyCheckDays,
                heatCycleDays = heatCycleDays,
                vaccinationLeadDays = vaccinationLeadDays,
                calvingLeadDays = calvingLeadDays,
                productionDropPercent = productionDropPercent,
                alertsEnabled = alertsEnabled,
            )
            _saved.value = true
            loadAlerts()
        }
    }

    fun dismissAlert(key: String) {
        val fid = farmId ?: return
        viewModelScope.launch {
            careRepository.setLocalAlertStatus(fid, key, "DISMISSED")
            loadAlerts()
        }
    }

    fun markRead(key: String) {
        val fid = farmId ?: return
        viewModelScope.launch {
            careRepository.setLocalAlertStatus(fid, key, "READ")
            loadAlerts()
        }
    }

    fun addFeedType(name: String, category: String, unit: String, unitCost: String) {
        val fid = farmId ?: return
        if (!canEditFeed()) {
            _error.value = "Missing feedEdit permission"
            return
        }
        viewModelScope.launch {
            careRepository.saveFeedType(fid, null, name, category, unit, unitCost.ifBlank { null }, null)
            _saved.value = true
        }
    }

    fun addConsumption(feedTypeId: String, cattleId: String?, date: String, qty: String, notes: String) {
        val fid = farmId ?: return
        if (!canEditFeed()) return
        viewModelScope.launch {
            careRepository.saveFeedConsumption(
                fid, feedTypeId, cattleId?.ifBlank { null }, null, date, qty, notes.ifBlank { null },
            )
            _saved.value = true
        }
    }

    fun addHealth(
        cattleId: String,
        type: String,
        date: String,
        title: String,
        nextDue: String,
        followUp: String,
        cost: String,
        linkedExpense: String,
    ) {
        val fid = farmId ?: return
        if (!canEditHealth()) {
            _error.value = "Missing healthEdit permission"
            return
        }
        if (!isIsoDate(date)) {
            _error.value = "Event date must be YYYY-MM-DD"
            return
        }
        if (nextDue.isNotBlank() && !isIsoDate(nextDue)) {
            _error.value = "Next due must be YYYY-MM-DD"
            return
        }
        if (followUp.isNotBlank() && !isIsoDate(followUp)) {
            _error.value = "Follow-up date must be YYYY-MM-DD"
            return
        }
        viewModelScope.launch {
            careRepository.saveHealthEvent(
                farmId = fid,
                cattleId = cattleId,
                eventType = type,
                eventDate = date,
                title = title,
                diagnosis = null,
                medication = null,
                notes = null,
                treatmentCost = cost.ifBlank { null },
                linkedExpenseId = linkedExpense.ifBlank { null },
                followUpDate = followUp.ifBlank { null },
                nextDueDate = nextDue.ifBlank { null },
            )
            _saved.value = true
            _error.value = null
            loadAlerts()
        }
    }

    private fun isIsoDate(value: String): Boolean =
        runCatching { java.time.LocalDate.parse(value.trim()) }.isSuccess

    fun addBreeding(cattleId: String, type: String, date: String, method: String, result: String) {
        val fid = farmId ?: return
        if (!canEditBreeding()) {
            _error.value = "Missing breedingEdit permission"
            return
        }
        viewModelScope.launch {
            careRepository.saveBreedingEvent(
                farmId = fid,
                cattleId = cattleId,
                eventType = type,
                eventDate = date,
                method = method.ifBlank { null },
                result = result.ifBlank { null },
                notes = null,
                calfTag = null,
            )
            _saved.value = true
        }
    }

    suspend fun cattleOptions() = farmId?.let { cattleRepository.listCattle(it) }.orEmpty()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareHubScreen(
    onBack: () -> Unit,
    onFeed: () -> Unit,
    onHealth: () -> Unit,
    onBreeding: () -> Unit,
    onAlerts: () -> Unit,
    onPrefs: () -> Unit,
    onStockActivity: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cattle care", style = MaterialTheme.typography.titleLarge) },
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
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            SectionHeader(
                title = "Care",
                subtitle = "Feed, veterinary, breeding, and alerts from live farm records.",
            )
            ModuleNavCard(
                title = "Stock feed / medication",
                subtitle = "Deduct feed or meds from inventory per animal",
                iconKind = DairyFarmIconKind.Feed,
                onClick = onStockActivity,
            )
            ModuleNavCard(
                title = "Feed management",
                subtitle = "Catalog and consumption — purchases stay in Expenses",
                iconKind = DairyFarmIconKind.Feed,
                onClick = onFeed,
            )
            ModuleNavCard(
                title = "Veterinary & health",
                subtitle = "Treatments, vaccines, and follow-ups",
                iconKind = DairyFarmIconKind.Vet,
                onClick = onHealth,
            )
            ModuleNavCard(
                title = "Breeding timeline",
                subtitle = "Heat, AI, pregnancy checks, and calving",
                iconKind = DairyFarmIconKind.Breeding,
                onClick = onBreeding,
            )
            ModuleNavCard(
                title = "Smart alerts",
                subtitle = "Vaccination and breeding reminders — not diagnoses",
                iconKind = DairyFarmIconKind.Alert,
                onClick = onAlerts,
            )
            ModuleNavCard(
                title = "Alert preferences",
                subtitle = "Gestation days and reminder thresholds",
                iconKind = DairyFarmIconKind.Settings,
                onClick = onPrefs,
            )
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FeedManagementScreen(onBack: () -> Unit, vm: CareViewModel = hiltViewModel()) {
    val types by vm.feedTypes.collectAsStateWithLifecycle()
    val rows by vm.consumptions.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var unitCost by remember { mutableStateOf("") }
    var feedTypeId by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    val totalCost = rows.mapNotNull { it.estimatedCost }.fold(java.math.BigDecimal.ZERO) { a, b ->
        a.add(com.dairyfarm.app.domain.Money.parse(b))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Feed", style = MaterialTheme.typography.titleLarge) },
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
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            Text(
                "Consumption estimates cost from catalog prices and does not create Expenses. Purchases belong in Expenses.",
                style = MaterialTheme.typography.bodySmall,
                color = DairyFarmColors.MutedText,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                CompactMetricCard(
                    label = "Feed types",
                    value = types.size.toString(),
                    iconKind = DairyFarmIconKind.Feed,
                    modifier = Modifier.weight(1f),
                )
                CompactMetricCard(
                    label = "Est. consumed",
                    value = DisplayFormat.moneyRs(com.dairyfarm.app.domain.Money.money2(totalCost)),
                    iconKind = DairyFarmIconKind.Cash,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 40,
                )
            }
            SuccessFeedback(visible = saved, message = "Feed saved")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            DairyFarmSectionLabel("Catalog")
            PremiumTextField(name, { name = it }, "Feed name")
            PremiumTextField(unitCost, { unitCost = it }, "Unit cost (optional)")
            if (vm.canEditFeed()) {
                PrimaryLoadingButton(
                    text = "Add feed type",
                    loading = false,
                    enabled = name.isNotBlank(),
                    onClick = {
                        vm.addFeedType(name, "GENERAL", "kg", unitCost)
                        name = ""
                        unitCost = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text("Missing feedEdit permission.", color = DairyFarmColors.MutedText, style = MaterialTheme.typography.bodySmall)
            }
            if (types.isEmpty()) {
                EmptyState(
                    title = "No feed types yet",
                    message = "Add a catalog item to start logging consumption.",
                    modifier = Modifier.padding(vertical = DairyFarmSpacing.sm),
                )
            } else {
                types.forEach { t ->
                    DairyFarmSurfaceCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                            ColorfulIconTile(kind = DairyFarmIconKind.Feed, size = 36.dp)
                            Column {
                                Text(t.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${t.unit} · ${t.unitCost ?: "No unit cost"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DairyFarmColors.MutedText,
                                )
                            }
                        }
                    }
                }
            }

            DairyFarmSectionLabel("Record consumption")
            if (types.isEmpty()) {
                Text("Add a feed type first.", color = DairyFarmColors.MutedText, style = MaterialTheme.typography.bodySmall)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs)) {
                    types.forEach { t ->
                        FilterChip(
                            selected = feedTypeId == t.id,
                            onClick = { feedTypeId = t.id },
                            label = { Text(t.name) },
                        )
                    }
                }
                PremiumTextField(date, { date = it }, "Date (YYYY-MM-DD)")
                PremiumTextField(qty, { qty = it }, "Quantity")
                if (vm.canEditFeed()) {
                    PrimaryLoadingButton(
                        text = "Save consumption",
                        loading = false,
                        enabled = feedTypeId.isNotBlank() && qty.isNotBlank(),
                        onClick = {
                            vm.addConsumption(feedTypeId, null, date, qty, "")
                            qty = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            DairyFarmSectionLabel("Recent consumption")
            if (rows.isEmpty()) {
                EmptyState(
                    title = "No consumption yet",
                    message = "Logged quantities will appear here with estimated cost.",
                    modifier = Modifier.padding(vertical = DairyFarmSpacing.sm),
                )
            } else {
                rows.take(20).forEach { c ->
                    DairyFarmSurfaceCard {
                        Text(c.consumedOn, style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
                        Text("Qty ${c.quantity}", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Est. ${c.estimatedCost ?: "—"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HealthHistoryScreen(
    onBack: () -> Unit,
    cattleIdFilter: String? = null,
    vm: CareViewModel = hiltViewModel(),
) {
    val events by vm.healthEvents.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var cattleId by remember { mutableStateOf(cattleIdFilter.orEmpty()) }
    var cattleOptions by remember { mutableStateOf(listOf<com.dairyfarm.app.data.local.entity.CattleEntity>()) }
    var type by remember { mutableStateOf("VACCINATION") }
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var nextDue by remember { mutableStateOf("") }
    var followUp by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var linkedExpense by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { cattleOptions = vm.cattleOptions() }
    LaunchedEffect(cattleIdFilter) {
        vm.setHealthCattleFilter(cattleIdFilter)
        if (cattleIdFilter != null) cattleId = cattleIdFilter
    }
    LaunchedEffect(cattleId) {
        if (cattleId.isNotBlank()) vm.setHealthCattleFilter(cattleId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Veterinary", style = MaterialTheme.typography.titleLarge) },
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
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            Text(
                "Treatment cost is a note only. Link an existing expense ID instead of posting a second expense.",
                style = MaterialTheme.typography.bodySmall,
                color = DairyFarmColors.MutedText,
            )
            SuccessFeedback(visible = saved, message = "Health event saved")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            DairyFarmSectionLabel("Animal")
            val eligible = cattleOptions.filter { it.status == "ACTIVE" || it.status == "DRY" }
            if (eligible.isEmpty()) {
                EmptyState(
                    title = "No eligible cattle",
                    message = "Add active or dry animals in Cattle Directory first.",
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs)) {
                    eligible.forEach { c ->
                        FilterChip(
                            selected = cattleId == c.id,
                            onClick = { cattleId = c.id },
                            label = { Text(c.tag) },
                        )
                    }
                }
            }

            DairyFarmSectionLabel("Event type")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs)) {
                listOf("VACCINATION", "TREATMENT", "DEWORMING", "VISIT", "ILLNESS").forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.replace('_', ' ').lowercase().replaceFirstChar { it.titlecase() }) })
                }
            }
            PremiumTextField(title, { title = it }, "Title")
            PremiumTextField(date, { date = it }, "Date (YYYY-MM-DD)")
            PremiumTextField(nextDue, { nextDue = it }, "Next due (optional)")
            PremiumTextField(followUp, { followUp = it }, "Follow-up date (optional)")
            PremiumTextField(cost, { cost = it }, "Treatment cost note")
            PremiumTextField(linkedExpense, { linkedExpense = it }, "Linked expense ID (optional)")
            if (vm.canEditHealth()) {
                PrimaryLoadingButton(
                    text = "Save health event",
                    loading = false,
                    enabled = cattleId.isNotBlank() && title.isNotBlank(),
                    onClick = {
                        vm.addHealth(cattleId, type, date, title, nextDue, followUp, cost, linkedExpense)
                        title = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text("Missing healthEdit permission.", color = DairyFarmColors.MutedText, style = MaterialTheme.typography.bodySmall)
            }

            DairyFarmSectionLabel("History")
            if (events.isEmpty()) {
                EmptyState(
                    title = "No health events",
                    message = "Vaccinations and treatments for the selected animal appear here.",
                )
            } else {
                events.forEach { e ->
                    DairyFarmSurfaceCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                            ColorfulIconTile(kind = DairyFarmIconKind.Vet, size = 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${e.eventDate} · ${e.eventType}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DairyFarmColors.MutedText,
                                )
                                e.nextDueDate?.let {
                                    Text("Next due $it", style = MaterialTheme.typography.labelSmall, color = DairyFarmColors.ForestGreen)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BreedingTimelineScreen(
    onBack: () -> Unit,
    cattleIdFilter: String? = null,
    vm: CareViewModel = hiltViewModel(),
) {
    val events by vm.breedingEvents.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var cattleId by remember { mutableStateOf(cattleIdFilter.orEmpty()) }
    var cattleOptions by remember { mutableStateOf(listOf<com.dairyfarm.app.data.local.entity.CattleEntity>()) }
    var type by remember { mutableStateOf("INSEMINATION") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var method by remember { mutableStateOf("AI") }
    var result by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { cattleOptions = vm.cattleOptions() }
    LaunchedEffect(cattleIdFilter) {
        vm.setBreedingCattleFilter(cattleIdFilter)
        if (cattleIdFilter != null) cattleId = cattleIdFilter
    }
    LaunchedEffect(cattleId) {
        if (cattleId.isNotBlank()) vm.setBreedingCattleFilter(cattleId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Breeding", style = MaterialTheme.typography.titleLarge) },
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
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            Text(
                "Expected calving = event date + ${com.dairyfarm.app.domain.BreedingDates.DEFAULT_GESTATION_DAYS} days. " +
                    "Pregnancy check = +${com.dairyfarm.app.domain.BreedingDates.DEFAULT_PREGNANCY_CHECK_DAYS} days. Adjust in Alert preferences.",
                style = MaterialTheme.typography.bodySmall,
                color = DairyFarmColors.MutedText,
            )
            SuccessFeedback(visible = saved, message = "Breeding event saved")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            DairyFarmSectionLabel("Animal")
            val females = cattleOptions.filter { it.gender != "MALE" }
            if (females.isEmpty()) {
                EmptyState(title = "No female cattle", message = "Breeding timeline needs heifers or cows in the directory.")
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs)) {
                    females.forEach { c ->
                        FilterChip(selected = cattleId == c.id, onClick = { cattleId = c.id }, label = { Text(c.tag) })
                    }
                }
            }

            DairyFarmSectionLabel("Event type")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xxs)) {
                listOf("HEAT", "INSEMINATION", "MATING", "PREGNANCY_CHECK", "CALVING").forEach { t ->
                    FilterChip(
                        selected = type == t,
                        onClick = { type = t },
                        label = { Text(t.replace('_', ' ').lowercase().replaceFirstChar { it.titlecase() }) },
                    )
                }
            }
            PremiumTextField(date, { date = it }, "Date (YYYY-MM-DD)")
            PremiumTextField(method, { method = it }, "Method")
            PremiumTextField(result, { result = it }, "Result (optional)")
            if (vm.canEditBreeding()) {
                PrimaryLoadingButton(
                    text = "Save breeding event",
                    loading = false,
                    enabled = cattleId.isNotBlank(),
                    onClick = { vm.addBreeding(cattleId, type, date, method, result) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text("Missing breedingEdit permission.", color = DairyFarmColors.MutedText, style = MaterialTheme.typography.bodySmall)
            }

            DairyFarmSectionLabel("Timeline")
            if (events.isEmpty()) {
                EmptyState(
                    title = "No breeding events",
                    message = "Heat, AI, pregnancy checks, and calving for the selected animal appear here.",
                )
            } else {
                events.forEach { e ->
                    DairyFarmSurfaceCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                            ColorfulIconTile(kind = DairyFarmIconKind.Breeding, size = 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text("${e.eventType} · ${e.eventDate}", style = MaterialTheme.typography.titleSmall)
                                e.expectedCalvingDate?.let {
                                    Text("Expected calving $it", style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
                                }
                                e.pregnancyCheckDueDate?.let {
                                    Text("Pregnancy check $it", style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsCenterScreen(
    onBack: () -> Unit,
    onPrefs: () -> Unit,
    vm: CareViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { vm.loadAlerts() }
    val alerts by vm.alerts.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Alerts", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = onPrefs) { Text("Prefs") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier
                .padding(padding)
                .padding(horizontal = DairyFarmSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = DairyFarmSpacing.sm),
        ) {
            item {
                DairyFarmSurfaceCard {
                    Text(
                        AlertCalculator.DISCLAIMER,
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }
            item {
                CompactMetricCard(
                    label = "Active alerts",
                    value = alerts.size.toString(),
                    iconKind = DairyFarmIconKind.Alert,
                )
            }
            if (alerts.isEmpty()) {
                item {
                    EmptyState(
                        title = "No active alerts",
                        message = "Vaccination and breeding reminders appear when due dates approach.",
                    )
                }
            }
            items(alerts, key = { it.alertKey }) { a ->
                val tone = when (a.severity.uppercase()) {
                    "URGENT", "CRITICAL", "HIGH" -> StatusTone.Danger
                    "WARNING" -> StatusTone.Warning
                    else -> StatusTone.Info
                }
                DairyFarmSurfaceCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                        ColorfulIconTile(kind = DairyFarmIconKind.Alert, size = 40.dp)
                        Column(Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                                StatusBadge(text = a.severity, tone = tone)
                                a.status.takeIf { it.isNotBlank() }?.let {
                                    StatusBadge(text = it, tone = StatusTone.Neutral)
                                }
                            }
                            Spacer(Modifier.height(DairyFarmSpacing.xxs))
                            Text(a.title, style = MaterialTheme.typography.titleSmall)
                            Text(a.message, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
                            Text(
                                listOfNotNull(a.cattleTag, a.dueDate).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = DairyFarmColors.MutedText,
                            )
                            Row {
                                TextButton(onClick = { vm.markRead(a.alertKey) }) { Text("Mark read") }
                                TextButton(onClick = { vm.dismissAlert(a.alertKey) }) { Text("Dismiss") }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(DairyFarmSpacing.md)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertPreferencesScreen(onBack: () -> Unit, vm: CareViewModel = hiltViewModel()) {
    val prefs by vm.alertPrefs.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var gestation by remember { mutableStateOf("280") }
    var pregCheck by remember { mutableStateOf("30") }
    var heatCycle by remember { mutableStateOf("21") }
    var vaccLead by remember { mutableStateOf("7") }
    var calvingLead by remember { mutableStateOf("14") }
    var dropPct by remember { mutableStateOf("30") }
    var enabled by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { vm.loadAlertPrefs() }
    LaunchedEffect(prefs) {
        gestation = prefs.gestationDays.toString()
        pregCheck = prefs.pregnancyCheckDays.toString()
        heatCycle = prefs.heatCycleDays.toString()
        vaccLead = prefs.vaccinationLeadDays.toString()
        calvingLead = prefs.calvingLeadDays.toString()
        dropPct = prefs.productionDropThreshold.multiply(java.math.BigDecimal(100))
            .setScale(0, java.math.RoundingMode.HALF_UP).toPlainString()
        enabled = prefs.alertsEnabled
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Alert preferences", style = MaterialTheme.typography.titleLarge) },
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
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            DairyFarmSurfaceCard {
                Text(
                    "Assumptions for expected dates and reminders. Offline uses last known values. Owner or Manager can save to the server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
            SuccessFeedback(visible = saved, message = "Preferences saved")
            error?.let { ErrorState(message = it) }

            FilterChip(
                selected = enabled,
                onClick = { enabled = !enabled },
                label = { Text(if (enabled) "Alerts enabled" else "Alerts disabled") },
            )
            PremiumTextField(gestation, { gestation = it }, "Gestation days")
            PremiumTextField(pregCheck, { pregCheck = it }, "Pregnancy check days after breeding")
            PremiumTextField(heatCycle, { heatCycle = it }, "Heat cycle days")
            PremiumTextField(vaccLead, { vaccLead = it }, "Vaccination lead days")
            PremiumTextField(calvingLead, { calvingLead = it }, "Calving lead days")
            PremiumTextField(dropPct, { dropPct = it }, "Production drop threshold %")
            if (vm.canEditAlertPrefs()) {
                PrimaryLoadingButton(
                    text = "Save preferences",
                    loading = false,
                    enabled = true,
                    onClick = {
                        vm.saveAlertPrefs(
                            gestationDays = gestation.toIntOrNull() ?: 280,
                            pregnancyCheckDays = pregCheck.toIntOrNull() ?: 30,
                            heatCycleDays = heatCycle.toIntOrNull() ?: 21,
                            vaccinationLeadDays = vaccLead.toIntOrNull() ?: 7,
                            calvingLeadDays = calvingLead.toIntOrNull() ?: 14,
                            productionDropPercent = dropPct.toIntOrNull() ?: 30,
                            alertsEnabled = enabled,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    "Only Owner or Manager may change preferences.",
                    color = DairyFarmColors.MutedText,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = { vm.loadAlerts() }) { Text("Refresh alerts") }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}
