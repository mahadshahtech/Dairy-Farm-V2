package com.dairyfarm.app.ui.cattle

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.MedicalServices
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.ReceiptUploadState
import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import com.dairyfarm.app.data.sync.CattleApi
import com.dairyfarm.app.data.sync.CattleRepository
import com.dairyfarm.app.data.sync.DuplicateCattleTagException
import com.dairyfarm.app.data.sync.DuplicateProductionSessionException
import com.dairyfarm.app.data.sync.InactiveCattleProductionException
import com.dairyfarm.app.domain.ProductionAnalytics
import com.dairyfarm.app.domain.ProductionAnalyticsSnapshot
import com.dairyfarm.core.designsystem.CattleListCard
import com.dairyfarm.core.designsystem.CattleProfileCard
import com.dairyfarm.core.designsystem.ChartCard
import com.dairyfarm.core.designsystem.ChipOption
import com.dairyfarm.core.designsystem.ColorfulIconTile
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.CompactNavRow
import com.dairyfarm.core.designsystem.DairyFarmChipRow
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmShapes
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.core.designsystem.HighlightStatCard
import com.dairyfarm.core.designsystem.ModulePrimaryCta
import com.dairyfarm.core.designsystem.PremiumActionButton
import com.dairyfarm.core.designsystem.PremiumTextField
import com.dairyfarm.core.designsystem.ProfitTrendChart
import com.dairyfarm.core.designsystem.QuickActionTile
import com.dairyfarm.core.designsystem.SafeFilterChip
import com.dairyfarm.core.designsystem.SearchField
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.SessionMetricCard
import com.dairyfarm.core.designsystem.StatusBadge
import com.dairyfarm.core.designsystem.StatusTone
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CattleViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val cattleRepository: CattleRepository,
    private val cattleApi: CattleApi,
    private val dbManager: FarmDatabaseManager,
) : ViewModel() {
    private val farmId: String? get() = authRepository.session.value?.farm?.id
    private val userId: String? get() = authRepository.session.value?.user?.id

    private val includeArchived = MutableStateFlow(false)
    val cattle: StateFlow<List<CattleEntity>> = combine(
        authRepository.session,
        includeArchived,
    ) { session, inc -> session to inc }
        .flatMapLatest { (session, inc) ->
            val fid = session?.farm?.id
            if (fid == null) {
                flowOf(emptyList())
            } else {
                cattleRepository.observeCattle(fid, inc)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())


    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved
    private val _analytics = MutableStateFlow<ProductionAnalyticsSnapshot?>(null)
    val analytics: StateFlow<ProductionAnalyticsSnapshot?> = _analytics
    private val _daily = MutableStateFlow<List<MilkProductionEntity>>(emptyList())
    val daily: StateFlow<List<MilkProductionEntity>> = _daily
    private val _remoteAnalytics = MutableStateFlow<Map<String, Any?>?>(null)
    val remoteAnalytics: StateFlow<Map<String, Any?>?> = _remoteAnalytics

    fun canEditCattle(): Boolean {
        val s = authRepository.session.value ?: return false
        if (s.membership.role == "OWNER") return true
        return s.membership.permissions?.get("cattleEdit") == true
    }

    fun canEditProduction(): Boolean {
        val s = authRepository.session.value ?: return false
        if (s.membership.role == "OWNER") return true
        return s.membership.permissions?.get("productionEdit") == true
    }

    fun setIncludeArchived(value: Boolean) {
        includeArchived.value = value
    }

    suspend fun loadCattle(id: String): CattleEntity? {
        val fid = farmId ?: return null
        var animal = cattleRepository.getCattle(fid, id) ?: return null
        if (!animal.photoRemoteKey.isNullOrBlank()) {
            val localMissing = animal.photoLocalPath == null ||
                !java.io.File(animal.photoLocalPath!!).exists()
            if (localMissing) {
                animal = cattleRepository.downloadAndCachePhoto(fid, id) ?: animal
            }
        }
        return animal
    }

    fun observeHistory(cattleId: String): FlowOrEmpty {
        val fid = farmId ?: return FlowOrEmpty(flowOf(emptyList()))
        return FlowOrEmpty(
            kotlinx.coroutines.flow.flow {
                emitAll(cattleRepository.observeProduction(fid, cattleId))
            },
        )
    }

    fun saveCattle(
        id: String?,
        tag: String,
        name: String,
        animalType: String,
        breed: String,
        dob: String,
        age: String,
        acqDate: String,
        acqCost: String,
        gender: String,
        lactation: String,
        productionStatus: String,
        weight: String,
        notes: String,
        identification: String,
        status: String,
        photoPath: String?,
        version: Long,
    ) {
        val fid = farmId ?: return
        if (!canEditCattle()) {
            _error.value = "Missing cattleEdit permission"
            return
        }
        viewModelScope.launch {
            _error.value = null
            runCatching {
                cattleRepository.saveCattleOffline(
                    farmId = fid,
                    id = id,
                    tag = tag,
                    name = name.ifBlank { null },
                    animalType = animalType,
                    breed = breed.ifBlank { null },
                    dateOfBirth = dob.ifBlank { null },
                    estimatedAgeYears = age.ifBlank { null },
                    acquisitionDate = acqDate.ifBlank { null },
                    acquisitionCost = acqCost.ifBlank { null },
                    gender = gender,
                    lactationStatus = lactation.ifBlank { null },
                    productionStatus = productionStatus.ifBlank { null },
                    weightKg = weight.ifBlank { null },
                    notes = notes.ifBlank { null },
                    identificationDetails = identification.ifBlank { null },
                    status = status,
                    photoSourcePath = photoPath,
                    expectedVersion = version,
                )
            }.onSuccess { _saved.value = true }
                .onFailure {
                    _error.value = when (it) {
                        is DuplicateCattleTagException -> it.message
                        else -> it.message ?: "Save failed"
                    }
                }
        }
    }

    fun archive(cattleId: String) {
        val fid = farmId ?: return
        if (!canEditCattle()) return
        viewModelScope.launch {
            cattleRepository.archiveCattleOffline(fid, cattleId)
        }
    }

    fun saveProduction(
        id: String?,
        cattleId: String,
        date: String,
        session: String,
        litres: String,
        notes: String,
        version: Long,
    ) {
        val fid = farmId ?: return
        if (!canEditProduction()) {
            _error.value = "Missing productionEdit permission"
            return
        }
        viewModelScope.launch {
            _error.value = null
            runCatching {
                cattleRepository.saveProductionOffline(
                    farmId = fid,
                    userId = userId,
                    id = id,
                    cattleId = cattleId,
                    productionDate = date,
                    session = session,
                    litres = litres,
                    notes = notes.ifBlank { null },
                    expectedVersion = version,
                )
            }.onSuccess { _saved.value = true }
                .onFailure {
                    _error.value = when (it) {
                        is DuplicateProductionSessionException,
                        is InactiveCattleProductionException,
                        -> it.message
                        else -> it.message ?: "Save failed"
                    }
                }
        }
    }

    fun voidProduction(id: String) {
        val fid = farmId ?: return
        viewModelScope.launch { cattleRepository.voidProductionOffline(fid, id) }
    }

    fun loadDaily(date: String = LocalDate.now().toString()) {
        val fid = farmId ?: return
        viewModelScope.launch {
            _daily.value = cattleRepository.listProductionInRange(fid, date, date)
        }
    }

    fun loadAnalytics() {
        val fid = farmId ?: return
        viewModelScope.launch {
            val ym = YearMonth.now()
            val from = ym.atDay(1).toString()
            val to = ym.atEndOfMonth().toString()
            val prods = cattleRepository.listProductionInRange(fid, from, to)
            val cattleList = cattleRepository.listCattle(fid)
            val sales = dbManager.dbForFarm(fid).milkSaleDao().listInRange(fid, from, to)
            _analytics.value = ProductionAnalytics.compute(
                fromDate = from,
                toDate = to,
                productions = prods,
                sales = sales,
                cattle = cattleList,
            )
            _remoteAnalytics.value = runCatching { cattleApi.analytics(from, to, null) }.getOrNull()
        }
    }

    fun resetSaved() {
        _saved.value = false
    }
}

/** Tiny holder to avoid exposing Flow import churn in callers that use collectAsState. */
class FlowOrEmpty(val flow: kotlinx.coroutines.flow.Flow<List<MilkProductionEntity>>)

private val cattleStatusOptions = listOf(
    ChipOption("ACTIVE", "Active"),
    ChipOption("DRY", "Dry"),
    ChipOption("SOLD", "Sold"),
    ChipOption("DECEASED", "Deceased"),
    ChipOption("ARCHIVED", "Archived"),
)

private val genderOptions = listOf(
    ChipOption("FEMALE", "Female"),
    ChipOption("MALE", "Male"),
    ChipOption("UNKNOWN", "Unknown"),
)

private val animalTypeOptions = listOf(
    ChipOption("COW", "Cow"),
    ChipOption("BUFFALO", "Buffalo"),
    ChipOption("BULL", "Bull"),
    ChipOption("HEIFER", "Heifer"),
    ChipOption("CALF", "Calf"),
)

private val lactationOptions = listOf(
    ChipOption("IN_MILK", "In milk"),
    ChipOption("DRY", "Dry"),
    ChipOption("PREGNANT", "Pregnant"),
    ChipOption("OPEN", "Open"),
)

private val sessionOptions = listOf(
    ChipOption("MORNING", "Morning"),
    ChipOption("AFTERNOON", "Afternoon"),
    ChipOption("EVENING", "Evening"),
)

private fun validLitres(rows: List<MilkProductionEntity>, session: String? = null): String {
    val sum = rows.asSequence()
        .filter { !it.voided && !it.deleted }
        .filter { session == null || it.session == session }
        .fold(BigDecimal.ZERO) { acc, row ->
            acc + (row.litres.toBigDecimalOrNull() ?: BigDecimal.ZERO)
        }
    return sum.setScale(3, RoundingMode.HALF_UP).toPlainString()
}

private fun cattleStatusTone(status: String): StatusTone = when (status.uppercase()) {
    "ACTIVE" -> StatusTone.Positive
    "DRY" -> StatusTone.Warning
    "SOLD", "DECEASED", "ARCHIVED" -> StatusTone.Danger
    else -> StatusTone.Neutral
}

private fun sessionLabel(session: String): String = when (session) {
    "MORNING" -> "Morning"
    "AFTERNOON" -> "Afternoon"
    "EVENING" -> "Evening"
    else -> session
}

private fun orDash(value: String?): String = value?.takeIf { it.isNotBlank() } ?: "—"

private fun volumeFloat(raw: String?): Float = raw?.toFloatOrNull() ?: 0f

@Composable
fun CattleHubScreen(
    onList: () -> Unit,
    onDaily: () -> Unit,
    onAnalytics: () -> Unit,
    onVsSales: () -> Unit,
    vm: CattleViewModel = hiltViewModel(),
) {
    val cattle by vm.cattle.collectAsStateWithLifecycle()
    val activeCount = cattle.count { it.status == "ACTIVE" && !it.deleted }
    var todayLitres by remember { mutableStateOf("0.000") }
    LaunchedEffect(Unit) {
        vm.loadDaily(LocalDate.now().toString())
    }
    val daily by vm.daily.collectAsStateWithLifecycle()
    LaunchedEffect(daily) {
        todayLitres = validLitres(daily)
    }
    val todayEntries = daily.count { !it.voided && !it.deleted }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
    ) {
        SectionHeader(
            title = "Cattle & production",
            subtitle = "Herd directory and production insights.",
        )
        if (vm.canEditCattle()) {
            ModulePrimaryCta(
                text = "Add cattle",
                onClick = onList,
                iconKind = DairyFarmIconKind.AddCattle,
            )
        }
        HighlightStatCard(
            label = "Today’s production",
            value = DisplayFormat.volumeLitres(todayLitres),
            caption = "$activeCount active cattle · tap to record",
            onClick = onDaily,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
        ) {
            CompactMetricCard(
                label = "Active cattle",
                value = activeCount.toString(),
                iconKind = DairyFarmIconKind.Cattle,
                modifier = Modifier.weight(1f),
            )
            CompactMetricCard(
                label = "Today’s entries",
                value = todayEntries.toString(),
                iconKind = DairyFarmIconKind.History,
                modifier = Modifier.weight(1f),
                enterDelayMs = 40,
            )
        }
        DairyFarmSectionLabel("Go to")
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
                QuickActionTile("Directory", DairyFarmIconKind.Cattle, onList, Modifier.weight(1f))
                QuickActionTile("Daily", DairyFarmIconKind.SessionMorning, onDaily, Modifier.weight(1f))
                QuickActionTile("Analytics", DairyFarmIconKind.Analytics, onAnalytics, Modifier.weight(1f))
                QuickActionTile("Milk sales", DairyFarmIconKind.Sale, onVsSales, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(DairyFarmSpacing.sm))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CattleListScreen(
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    vm: CattleViewModel = hiltViewModel(),
) {
    val rows by vm.cattle.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var includeArchived by remember { mutableStateOf(false) }
    val filtered = rows.filter { animal ->
        (status.isEmpty() || animal.status == status) &&
            (query.isBlank() ||
                animal.tag.contains(query, ignoreCase = true) ||
                animal.name?.contains(query, ignoreCase = true) == true)
    }
    val canAdd = vm.canEditCattle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Directory", style = MaterialTheme.typography.titleLarge) },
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
        floatingActionButton = {
            if (canAdd && filtered.isNotEmpty()) {
                FloatingActionButton(onClick = onAdd, containerColor = DairyFarmColors.ForestGreen) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add cattle", tint = MaterialTheme.colorScheme.onPrimary)
                }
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
                value = query,
                onValueChange = { query = it },
                placeholder = "Search tag or name",
            )
            Spacer(Modifier.height(DairyFarmSpacing.xxs))
            DairyFarmChipRow(
                options = cattleStatusOptions,
                selectedId = status,
                onSelect = { status = it },
                includeAll = true,
            )
            Spacer(Modifier.height(DairyFarmSpacing.xxs))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
            ) {
                SafeFilterChip(
                    selected = includeArchived,
                    label = "Archived",
                    onClick = {
                        includeArchived = !includeArchived
                        vm.setIncludeArchived(includeArchived)
                    },
                )
                Text(
                    if (includeArchived) "Archived animals are included" else "Include archived animals",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
            Spacer(Modifier.height(DairyFarmSpacing.xs))
            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 88.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = androidx.compose.ui.res.painterResource(
                            com.dairyfarm.app.R.drawable.illust_cattle_empty,
                        ),
                        contentDescription = "Illustrated dairy cow on pasture",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Spacer(Modifier.height(DairyFarmSpacing.sm))
                    Text(
                        text = if (rows.isEmpty()) "No cattle added yet" else "No cattle match",
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(DairyFarmSpacing.xxs))
                    Text(
                        text = if (rows.isEmpty()) {
                            "Add your first animal to build profiles, track health, and record milk production."
                        } else {
                            "Try another tag, name, or status."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = DairyFarmColors.MutedText,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = DairyFarmSpacing.md),
                    )
                    if (rows.isEmpty() && canAdd) {
                        Spacer(Modifier.height(DairyFarmSpacing.md))
                        ModulePrimaryCta(
                            text = "Add cattle",
                            onClick = onAdd,
                            iconKind = DairyFarmIconKind.AddCattle,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                    contentPadding = PaddingValues(bottom = 88.dp),
                ) {
                    items(filtered, key = { it.id }) { animal ->
                        CattleListCard(
                            tag = animal.tag,
                            name = animal.name ?: "Unnamed",
                            status = animal.status,
                            detail = "${animal.breed ?: animal.animalType} · ${animal.gender}",
                            pendingSync = animal.syncState.name != "SYNCED",
                            onClick = { onOpen(animal.id) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CattleFormScreen(
    cattleId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: CattleViewModel = hiltViewModel(),
) {
    var tag by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var animalType by remember { mutableStateOf("COW") }
    var breed by remember { mutableStateOf("") }
    var dob by remember { mutableStateOf("") }
    var age by remember { mutableStateOf("") }
    var acqDate by remember { mutableStateOf("") }
    var acqCost by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf("FEMALE") }
    var lactation by remember { mutableStateOf("") }
    var productionStatus by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var identification by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("ACTIVE") }
    var version by remember { mutableStateOf(0L) }
    var photoPath by remember { mutableStateOf<String?>(null) }
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val dest = File(context.cacheDir, "cattle_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            if (dest.exists() && dest.length() > 0) photoPath = dest.absolutePath
        }
    }
    val preview = remember(photoPath) {
        photoPath?.let { path ->
            runCatching {
                val file = File(path)
                if (file.exists()) BitmapFactory.decodeFile(path) else null
            }.getOrNull()
        }
    }

    LaunchedEffect(cattleId) {
        vm.resetSaved()
        if (cattleId != null) {
            vm.loadCattle(cattleId)?.let { animal ->
                tag = animal.tag
                name = animal.name.orEmpty()
                animalType = animal.animalType
                breed = animal.breed.orEmpty()
                dob = animal.dateOfBirth.orEmpty()
                age = animal.estimatedAgeYears.orEmpty()
                acqDate = animal.acquisitionDate.orEmpty()
                acqCost = animal.acquisitionCost.orEmpty()
                gender = animal.gender
                lactation = animal.lactationStatus.orEmpty()
                productionStatus = animal.productionStatus.orEmpty()
                weight = animal.weightKg.orEmpty()
                notes = animal.notes.orEmpty()
                identification = animal.identificationDetails.orEmpty()
                status = animal.status
                version = animal.serverVersion
                photoPath = animal.photoLocalPath
            }
        }
    }
    LaunchedEffect(saved) { if (saved) onSaved() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (cattleId == null) "Add cattle" else "Edit cattle",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            FormSaveBar(
                text = if (cattleId == null) "Save cattle" else "Save changes",
                enabled = tag.isNotBlank() && vm.canEditCattle(),
                message = error,
                onSave = {
                    vm.saveCattle(
                        cattleId, tag, name, animalType, breed, dob, age, acqDate, acqCost,
                        gender, lactation, productionStatus, weight, notes, identification,
                        status, photoPath, version,
                    )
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
                .padding(horizontal = DairyFarmSpacing.screen)
                .padding(top = DairyFarmSpacing.xs, bottom = DairyFarmSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            DairyFarmSectionLabel("Identity")
            PremiumTextField(value = tag, onValueChange = { tag = it }, label = "Tag *")
            PremiumTextField(value = name, onValueChange = { name = it }, label = "Name / nickname")
            Text("Animal type", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
            DairyFarmChipRow(
                options = animalTypeOptions,
                selectedId = animalType,
                onSelect = { animalType = it },
                includeAll = false,
            )
            PremiumTextField(value = animalType, onValueChange = { animalType = it }, label = "Animal type")
            PremiumTextField(value = breed, onValueChange = { breed = it }, label = "Breed")
            Text("Gender", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
            DairyFarmChipRow(
                options = genderOptions,
                selectedId = gender,
                onSelect = { gender = it },
                includeAll = false,
            )
            DairyFarmSectionLabel("Dates & cost")
            PremiumTextField(value = dob, onValueChange = { dob = it }, label = "Date of birth (YYYY-MM-DD)")
            PremiumTextField(
                value = age,
                onValueChange = { age = it },
                label = "Estimated age (years)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            PremiumTextField(value = acqDate, onValueChange = { acqDate = it }, label = "Acquisition date")
            PremiumTextField(
                value = acqCost,
                onValueChange = { acqCost = it },
                label = "Acquisition cost (Rs.)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Text("Lactation", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
            DairyFarmChipRow(
                options = lactationOptions,
                selectedId = lactation,
                onSelect = { lactation = it },
                includeAll = false,
            )
            PremiumTextField(value = lactation, onValueChange = { lactation = it }, label = "Lactation status")
            PremiumTextField(value = productionStatus, onValueChange = { productionStatus = it }, label = "Production status")
            PremiumTextField(
                value = weight,
                onValueChange = { weight = it },
                label = "Weight (kg)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            PremiumTextField(
                value = identification,
                onValueChange = { identification = it },
                label = "Identification details",
                singleLine = false,
            )
            PremiumTextField(
                value = notes,
                onValueChange = { notes = it },
                label = "Notes",
                singleLine = false,
            )
            Text("Status", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
            DairyFarmChipRow(
                options = cattleStatusOptions,
                selectedId = status,
                onSelect = { status = it },
                includeAll = false,
            )
            DairyFarmSectionLabel("Photo")
            if (preview != null) {
                Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = "Selected cattle photo",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(DairyFarmShapes.cardSm),
                    contentScale = ContentScale.Crop,
                )
            }
            Surface(
                shape = DairyFarmShapes.cardSm,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, DairyFarmColors.OutlineLight),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
            ) {
                Row(
                    Modifier.padding(DairyFarmSpacing.cardPad),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ColorfulIconTile(kind = DairyFarmIconKind.Cattle, size = 36.dp)
                    Spacer(Modifier.width(DairyFarmSpacing.sm))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (photoPath == null) "Attach photo" else "Photo selected",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            if (photoPath == null) "Optional · uploads after the animal syncs"
                            else "Ready to upload on next sync",
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                    }
                    Icon(Icons.Outlined.Photo, contentDescription = null, tint = DairyFarmColors.MutedText)
                }
            }
            if (!vm.canEditCattle()) {
                Text(
                    "You don’t have permission to edit cattle.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CattleProfileScreen(
    cattleId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onHistory: () -> Unit,
    onAddProduction: () -> Unit,
    onHealth: () -> Unit = {},
    onBreeding: () -> Unit = {},
    onActivityTimeline: () -> Unit = {},
    vm: CattleViewModel = hiltViewModel(),
) {
    var cattle by remember { mutableStateOf<CattleEntity?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }
    LaunchedEffect(cattleId) {
        cattle = vm.loadCattle(cattleId)
        loaded = true
    }
    val photoBitmap = remember(cattle?.photoLocalPath) {
        cattle?.photoLocalPath?.let { path ->
            runCatching {
                val file = File(path)
                if (file.exists()) BitmapFactory.decodeFile(path) else null
            }.getOrNull()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(cattle?.tag ?: "Profile", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (vm.canEditCattle() && cattle != null) {
                        TextButton(onClick = onEdit) { Text("Edit") }
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        val animal = cattle
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            when {
                !loaded -> Text("Loading…", color = DairyFarmColors.MutedText)
                animal == null -> EmptyState(
                    title = "Cattle not found",
                    message = "This animal is no longer on this device.",
                )
                else -> {
                    CattleProfileCard(
                        name = animal.name ?: "Unnamed",
                        breed = animal.breed?.takeIf { it.isNotBlank() } ?: animal.animalType,
                        tagId = animal.tag,
                        ageLabel = animal.estimatedAgeYears?.takeIf { it.isNotBlank() }?.let { "$it yrs" },
                        photo = if (photoBitmap == null) {
                            null
                        } else {
                            {
                                Image(
                                    bitmap = photoBitmap.asImageBitmap(),
                                    contentDescription = "Cattle photo",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        },
                    )
                    when {
                        photoBitmap == null && animal.photoUploadState == ReceiptUploadState.FAILED -> Text(
                            "Photo file missing or upload failed — re-attach from Edit.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        photoBitmap == null && animal.photoRemoteKey != null && animal.photoLocalPath == null -> Text(
                            "Photo on server; local copy not cached yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                    ) {
                        StatusBadge(text = animal.status, tone = cattleStatusTone(animal.status))
                        if (animal.syncState.name != "SYNCED") {
                            StatusBadge(text = "Pending sync", tone = StatusTone.Warning)
                        }
                    }
                    DairyFarmSurfaceCard {
                        DetailLine("Type", animal.animalType)
                        DetailLine("Gender", animal.gender)
                        DetailLine("Breed", orDash(animal.breed))
                        DetailLine("Lactation", orDash(animal.lactationStatus))
                        DetailLine("Production", orDash(animal.productionStatus))
                        DetailLine("Date of birth", orDash(animal.dateOfBirth))
                        DetailLine("Age", orDash(animal.estimatedAgeYears))
                        DetailLine("Acquired", orDash(animal.acquisitionDate))
                        DetailLine(
                            "Cost",
                            animal.acquisitionCost?.takeIf { it.isNotBlank() }?.let { DisplayFormat.moneyRs(it) } ?: "—",
                        )
                        DetailLine(
                            "Weight",
                            animal.weightKg?.takeIf { it.isNotBlank() }?.let { "$it kg" } ?: "—",
                        )
                        DetailLine("Identification", orDash(animal.identificationDetails))
                    }
                    if (!animal.notes.isNullOrBlank()) {
                        DairyFarmSurfaceCard {
                            Text("Notes", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
                            Spacer(Modifier.height(DairyFarmSpacing.xxs))
                            Text(animal.notes, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    DairyFarmSectionLabel("Actions")
                    CompactNavRow(
                        title = "Activity timeline",
                        subtitle = "Feed, medication, health, milk, breeding",
                        icon = Icons.Outlined.History,
                        onClick = onActivityTimeline,
                    )
                    CompactNavRow(
                        title = "Production history",
                        subtitle = "Sessions recorded for this animal",
                        icon = Icons.Outlined.History,
                        onClick = onHistory,
                    )
                    if (vm.canEditProduction()) {
                        CompactNavRow(
                            title = "Add production entry",
                            subtitle = "Morning, afternoon, or evening",
                            icon = Icons.Outlined.LocalDrink,
                            onClick = onAddProduction,
                        )
                    }
                    CompactNavRow(
                        title = "Health & veterinary",
                        subtitle = "Treatments and vet visits",
                        icon = Icons.Outlined.MedicalServices,
                        onClick = onHealth,
                    )
                    CompactNavRow(
                        title = "Breeding timeline",
                        subtitle = "Heats, services, and calvings",
                        icon = Icons.Outlined.Favorite,
                        onClick = onBreeding,
                    )
                    if (vm.canEditCattle() && animal.status != "ARCHIVED") {
                        CompactNavRow(
                            title = "Archive cattle",
                            subtitle = "Keeps historical production",
                            icon = Icons.Outlined.Archive,
                            onClick = { confirmArchive = true },
                        )
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.sm))
        }
    }
    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text("Archive cattle?") },
            text = { Text("Historical production is kept. This does not permanently delete records.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmArchive = false
                    vm.archive(cattleId)
                    onBack()
                }) { Text("Archive") }
            },
            dismissButton = { TextButton(onClick = { confirmArchive = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CattleProductionHistoryScreen(
    cattleId: String,
    onBack: () -> Unit,
    vm: CattleViewModel = hiltViewModel(),
) {
    val holder = remember(cattleId) { vm.observeHistory(cattleId) }
    val rows by holder.flow.collectAsStateWithLifecycle(emptyList())
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Production history", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (rows.isEmpty()) {
            EmptyState(
                title = "No production entries",
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                message = "Sessions you record for this animal show up here.",
            )
        } else {
            LazyColumn(
                Modifier
                    .padding(padding)
                    .padding(horizontal = DairyFarmSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
                contentPadding = PaddingValues(vertical = DairyFarmSpacing.sm),
            ) {
                items(rows, key = { it.id }) { entry ->
                    DairyFarmSurfaceCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorfulIconTile(kind = DairyFarmIconKind.Milk, size = 40.dp)
                            Spacer(Modifier.width(DairyFarmSpacing.sm))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${entry.productionDate} · ${sessionLabel(entry.session)}",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    DisplayFormat.volumeLitres(entry.litres),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DairyFarmColors.MilkBlue,
                                )
                                if (!entry.notes.isNullOrBlank()) {
                                    Text(
                                        entry.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DairyFarmColors.MutedText,
                                    )
                                }
                            }
                            if (entry.voided || entry.deleted) {
                                StatusBadge(text = "Voided", tone = StatusTone.Danger)
                            } else if (vm.canEditProduction()) {
                                TextButton(onClick = { vm.voidProduction(entry.id) }) { Text("Void") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyProductionScreen(
    onBack: () -> Unit,
    onAdd: () -> Unit,
    vm: CattleViewModel = hiltViewModel(),
) {
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    val rows by vm.daily.collectAsStateWithLifecycle()
    val herd by vm.cattle.collectAsStateWithLifecycle()
    LaunchedEffect(date) { vm.loadDaily(date) }
    val herdById = remember(herd) { herd.associateBy { it.id } }
    val morning = validLitres(rows, "MORNING")
    val afternoon = validLitres(rows, "AFTERNOON")
    val evening = validLitres(rows, "EVENING")
    val total = validLitres(rows)
    val canAdd = vm.canEditProduction()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Daily production", style = MaterialTheme.typography.titleLarge) },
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
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            PremiumTextField(value = date, onValueChange = { date = it }, label = "Date")
            if (canAdd) {
                ModulePrimaryCta(
                    text = "Add production",
                    onClick = onAdd,
                    iconKind = DairyFarmIconKind.AddMilk,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                SessionMetricCard(
                    label = "Morning",
                    value = DisplayFormat.volume(morning),
                    kind = DairyFarmIconKind.SessionMorning,
                    modifier = Modifier.weight(1f),
                )
                SessionMetricCard(
                    label = "Afternoon",
                    value = DisplayFormat.volume(afternoon),
                    kind = DairyFarmIconKind.SessionAfternoon,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 40,
                )
                SessionMetricCard(
                    label = "Evening",
                    value = DisplayFormat.volume(evening),
                    kind = DairyFarmIconKind.SessionEvening,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 80,
                )
            }
            HighlightStatCard(
                label = "Total from valid entries",
                value = DisplayFormat.volumeLitres(total),
                caption = "Voided rows stay in the list and are left out of this total.",
            )
            Text(
                "Animals without an entry are omitted (missing ≠ zero).",
                style = MaterialTheme.typography.bodySmall,
                color = DairyFarmColors.MutedText,
            )
            DairyFarmSectionLabel("Entries")
            if (rows.isEmpty()) {
                EmptyState(
                    title = "No entries for this date",
                    message = "Use Add production above for a morning, afternoon, or evening session.",
                )
            } else {
                rows.forEach { entry ->
                    val animal = herdById[entry.cattleId]
                    val title = animal?.let { listed ->
                        listOfNotNull(listed.tag, listed.name?.takeIf { it.isNotBlank() }).joinToString(" · ")
                    } ?: "Cattle ${entry.cattleId.take(8)}"
                    DairyFarmSurfaceCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorfulIconTile(kind = DairyFarmIconKind.Milk, size = 36.dp)
                            Spacer(Modifier.width(DairyFarmSpacing.sm))
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${sessionLabel(entry.session)} · ${DisplayFormat.volumeLitres(entry.litres)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DairyFarmColors.MutedText,
                                )
                            }
                            if (entry.voided || entry.deleted) {
                                StatusBadge(text = "Voided", tone = StatusTone.Danger)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.sm))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductionFormScreen(
    productionId: String?,
    presetCattleId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    vm: CattleViewModel = hiltViewModel(),
) {
    val herd by vm.cattle.collectAsStateWithLifecycle()
    val milking = herd.filter { it.status == "ACTIVE" || it.status == "DRY" || it.id == presetCattleId }
    var cattleId by remember { mutableStateOf(presetCattleId.orEmpty()) }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var session by remember { mutableStateOf("MORNING") }
    var litres by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    val error by vm.error.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.resetSaved() }
    LaunchedEffect(saved) { if (saved) onSaved() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Production entry", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            FormSaveBar(
                text = "Save entry",
                enabled = cattleId.isNotBlank() && litres.isNotBlank() && vm.canEditProduction(),
                message = error,
                onSave = {
                    vm.saveProduction(productionId, cattleId, date, session, litres, notes, 0)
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
                .padding(horizontal = DairyFarmSpacing.screen)
                .padding(top = DairyFarmSpacing.xs, bottom = DairyFarmSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            DairyFarmSectionLabel("Animal")
            if (milking.isEmpty()) {
                Text(
                    "No active cattle. Register an animal first.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                DairyFarmChipRow(
                    options = milking.map { animal ->
                        ChipOption(
                            animal.id,
                            listOfNotNull(animal.tag, animal.name?.takeIf { it.isNotBlank() }).joinToString(" "),
                        )
                    },
                    selectedId = cattleId,
                    onSelect = { cattleId = it },
                    includeAll = false,
                )
            }
            PremiumTextField(value = date, onValueChange = { date = it }, label = "Date")
            Text("Session", style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
            DairyFarmChipRow(
                options = sessionOptions,
                selectedId = session,
                onSelect = { session = it },
                includeAll = false,
            )
            PremiumTextField(
                value = litres,
                onValueChange = { litres = it },
                label = "Litres",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            PremiumTextField(
                value = notes,
                onValueChange = { notes = it },
                label = "Notes",
                singleLine = false,
            )
            if (!vm.canEditProduction()) {
                Text(
                    "You don’t have permission to edit production.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductionAnalyticsScreen(
    onBack: () -> Unit,
    vm: CattleViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { vm.loadAnalytics() }
    val snap by vm.analytics.collectAsStateWithLifecycle()
    val remote by vm.remoteAnalytics.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Production analytics", style = MaterialTheme.typography.titleLarge) },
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
                .padding(horizontal = DairyFarmSpacing.screen)
                .padding(top = DairyFarmSpacing.xs, bottom = DairyFarmSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
        ) {
            val report = snap
            if (report == null) {
                Text("Loading…", color = DairyFarmColors.MutedText)
            } else {
                if (report.isProvisional) {
                    Text(
                        "Provisional — includes unsynced local entries.",
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                HighlightStatCard(
                    label = "Produced",
                    value = DisplayFormat.volumeLitres(report.totalLitresProduced),
                    caption = "${report.fromDate} → ${report.toDate}",
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
                ) {
                    CompactMetricCard(
                        label = "Milking cattle",
                        value = report.activeMilkingCattleCount.toString(),
                        iconKind = DairyFarmIconKind.Cattle,
                        modifier = Modifier.weight(1f),
                    )
                    CompactMetricCard(
                        label = "Avg / recorded day",
                        value = DisplayFormat.volume(report.averageDailyOnRecordedDays),
                        iconKind = DairyFarmIconKind.Milk,
                        modifier = Modifier.weight(1f),
                        enterDelayMs = 40,
                    )
                }
                DairyFarmSectionLabel("Sessions")
                val morning = report.bySession["MORNING"]
                val afternoon = report.bySession["AFTERNOON"]
                val evening = report.bySession["EVENING"]
                val sessionValues = listOf(volumeFloat(morning), volumeFloat(afternoon), volumeFloat(evening))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
                ) {
                    SessionMetricCard(
                        label = "Morning",
                        value = DisplayFormat.volume(morning ?: "0"),
                        kind = DairyFarmIconKind.SessionMorning,
                        modifier = Modifier.weight(1f),
                    )
                    SessionMetricCard(
                        label = "Afternoon",
                        value = DisplayFormat.volume(afternoon ?: "0"),
                        kind = DairyFarmIconKind.SessionAfternoon,
                        modifier = Modifier.weight(1f),
                        enterDelayMs = 40,
                    )
                    SessionMetricCard(
                        label = "Evening",
                        value = DisplayFormat.volume(evening ?: "0"),
                        kind = DairyFarmIconKind.SessionEvening,
                        modifier = Modifier.weight(1f),
                        enterDelayMs = 80,
                    )
                }
                if (sessionValues.any { it > 0.0005f }) {
                    ChartCard(
                        title = "Session mix",
                        subtitle = "Morning · afternoon · evening",
                    ) {
                        ProfitTrendChart(
                            values = sessionValues,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp),
                            barColor = DairyFarmColors.MilkBlue,
                        )
                    }
                } else {
                    Text(
                        "No litres recorded for these sessions yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
                val trendValues = report.dailyTrend.map { volumeFloat(it.second) }
                if (trendValues.isNotEmpty() && trendValues.any { it > 0.0005f }) {
                    ChartCard(
                        title = "Daily production",
                        subtitle = "Recorded days only — missing days are omitted",
                    ) {
                        ProfitTrendChart(
                            values = trendValues,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp),
                            barColor = DairyFarmColors.LeafGreen,
                        )
                    }
                }
                if (report.highestProducers.isEmpty()) {
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(
                            com.dairyfarm.app.R.drawable.illust_production_empty,
                        ),
                        contentDescription = "Milk production illustration",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(DairyFarmShapes.card),
                        contentScale = ContentScale.Fit,
                    )
                    EmptyState(
                        title = "No production yet",
                        message = "Record morning, afternoon, or evening sessions to see rankings. Missing days are not treated as zero.",
                    )
                    Spacer(Modifier.height(72.dp))
                } else {
                    DairyFarmSectionLabel("Highest producers")
                    report.highestProducers.forEach { animal -> ProducerRow(animal) }
                    DairyFarmSectionLabel("Lowest among recorded")
                    report.lowestProducers.forEach { animal -> ProducerRow(animal) }
                    Text(
                        "Animals with no entries are omitted (missing ≠ zero).",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
                remote?.let { server ->
                    DairyFarmSectionLabel("Server analytics")
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
                    ) {
                        CompactMetricCard(
                            label = "Produced",
                            value = DisplayFormat.volumeLitres(server["totalLitresProduced"]?.toString()),
                            iconKind = DairyFarmIconKind.Milk,
                            modifier = Modifier.weight(1f),
                        )
                        CompactMetricCard(
                            label = "Sold",
                            value = DisplayFormat.volumeLitres(server["litresSold"]?.toString()),
                            iconKind = DairyFarmIconKind.Sale,
                            modifier = Modifier.weight(1f),
                            enterDelayMs = 40,
                        )
                    }
                    CompactMetricCard(
                        label = "Unreconciled",
                        value = DisplayFormat.volumeLitres(server["unreconciledVolume"]?.toString()),
                        iconKind = DairyFarmIconKind.Analytics,
                        modifier = Modifier.fillMaxWidth(),
                        enterDelayMs = 80,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductionVsSalesScreen(
    onBack: () -> Unit,
    vm: CattleViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { vm.loadAnalytics() }
    val remote by vm.remoteAnalytics.collectAsStateWithLifecycle()
    val snap by vm.analytics.collectAsStateWithLifecycle()
    val produced = remote?.get("totalLitresProduced") as? String ?: snap?.totalLitresProduced ?: "—"
    val sold = remote?.get("litresSold") as? String ?: snap?.litresSold ?: "—"
    val unrec = remote?.get("unreconciledVolume") as? String ?: snap?.unreconciledVolume ?: "—"
    val source = when {
        remote?.get("totalLitresProduced") is String -> "Server figures for this period"
        snap != null -> if (snap?.isProvisional == true) {
            "On this device · includes unsynced entries"
        } else {
            "On this device"
        }
        else -> null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Production vs sales", style = MaterialTheme.typography.titleLarge) },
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
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            if (snap == null && remote == null) {
                Text("Loading…", color = DairyFarmColors.MutedText)
            } else {
                snap?.let {
                    Text(
                        "${it.fromDate} → ${it.toDate}",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
                if (source != null) {
                    Text(source, style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
                }
                HighlightStatCard(label = "Litres produced", value = DisplayFormat.volumeLitres(produced))
                HighlightStatCard(label = "Litres sold", value = DisplayFormat.volumeLitres(sold))
                HighlightStatCard(
                    label = "Unreconciled volume",
                    value = DisplayFormat.volumeLitres(unrec),
                    caption = "Produced minus sold. Not wastage or inventory.",
                )
                DairyFarmSurfaceCard {
                    Text(
                        "Unreconciled volume is produced minus sold for the period — not automatically wastage or inventory. Milk may be retained, consumed, discarded, or sold on another date.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                    Spacer(Modifier.height(DairyFarmSpacing.xs))
                    Text(
                        "Open Finance for cost per litre sold vs produced.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }
        }
    }
}

@Composable
private fun FormSaveBar(
    text: String,
    enabled: Boolean,
    message: String?,
    onSave: () -> Unit,
) {
    Surface(tonalElevation = 2.dp, shadowElevation = 6.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
        ) {
            if (message != null) {
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(DairyFarmSpacing.xxs))
            }
            PremiumActionButton(text = text, enabled = enabled, onClick = onSave)
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = DairyFarmSpacing.sm),
        )
    }
}

@Composable
private fun SessionFigure(label: String, litres: String?, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = DairyFarmColors.MutedText)
        Text(
            litres?.let { DisplayFormat.volumeLitres(it) } ?: "—",
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun ProducerRow(animal: com.dairyfarm.app.domain.AnimalProductionTotal) {
    DairyFarmSurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorfulIconTile(kind = DairyFarmIconKind.Cattle, size = 36.dp)
            Spacer(Modifier.width(DairyFarmSpacing.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    listOfNotNull(animal.tag, animal.name?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "${DisplayFormat.volumeLitres(animal.totalLitres)} · ${DisplayFormat.count(animal.daysRecorded)} days · ${DisplayFormat.count(animal.entryCount)} entries",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
        }
    }
}
