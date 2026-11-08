package com.dairyfarm.app.ui.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.auth.SessionSnapshot
import com.dairyfarm.app.data.local.entity.InventoryCategoryEntity
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.sync.InventoryRepository
import com.dairyfarm.app.data.sync.ItemOnHandRow
import com.dairyfarm.app.domain.InventoryUnits
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InventoryAccess(
    val canView: Boolean = true,
    val canEdit: Boolean = true,
    val canAdjust: Boolean = false,
)

data class InventoryHubUiState(
    val loading: Boolean = true,
    val access: InventoryAccess = InventoryAccess(),
    val itemCount: Int = 0,
    val lowStockCount: Int = 0,
    val totalSkusWithStock: Int = 0,
    val error: String? = null,
)

private fun accessFor(session: SessionSnapshot) = InventoryAccess(
    canView = InventoryPermissions.canView(session),
    canEdit = InventoryPermissions.canEdit(session),
    canAdjust = InventoryPermissions.canAdjust(session),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InventoryHubViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val inventoryRepository: InventoryRepository,
) : ViewModel() {
    val state: StateFlow<InventoryHubUiState> = authRepository.session.flatMapLatest { session ->
        if (session == null) {
            return@flatMapLatest flowOf(
                InventoryHubUiState(loading = false, error = "Not signed in"),
            )
        }
        if (!InventoryPermissions.canView(session)) {
            return@flatMapLatest flowOf(
                InventoryHubUiState(
                    loading = false,
                    access = accessFor(session),
                    error = "No inventory access",
                ),
            )
        }
        val farmId = session.farm.id
        viewModelScope.launch {
            inventoryRepository.ensureDefaultCategories(farmId)
            inventoryRepository.syncRemoteCategories(farmId)
        }
        inventoryRepository.observeItemsWithOnHand(farmId).map { rows ->
            InventoryHubUiState(
                loading = false,
                access = accessFor(session),
                itemCount = rows.size,
                lowStockCount = rows.count { it.lowStock },
                totalSkusWithStock = rows.count { BigDecimal(it.onHand) > BigDecimal.ZERO },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryHubUiState())
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InventoryItemsViewModel @Inject constructor(
    authRepository: AuthRepository,
    private val inventoryRepository: InventoryRepository,
) : ViewModel() {
    private val categoryFilter = MutableStateFlow("")

    val access: StateFlow<InventoryAccess> = authRepository.session.map { session ->
        session?.let { accessFor(it) } ?: InventoryAccess()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryAccess())

    val categories: StateFlow<List<InventoryCategoryEntity>> = authRepository.session.flatMapLatest { session ->
        val farmId = session?.farm?.id ?: return@flatMapLatest flowOf(emptyList())
        viewModelScope.launch { inventoryRepository.ensureDefaultCategories(farmId) }
        inventoryRepository.observeCategories(farmId, includeInactive = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val items: StateFlow<List<ItemOnHandRow>> = combine(
        authRepository.session,
        categoryFilter,
    ) { session, cat -> session to cat }
        .flatMapLatest { (session, cat) ->
            val farmId = session?.farm?.id ?: return@flatMapLatest flowOf(emptyList())
            inventoryRepository.observeItemsWithOnHand(farmId, categoryId = cat)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setCategoryFilter(categoryId: String) {
        categoryFilter.value = categoryId
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InventoryItemFormViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val inventoryRepository: InventoryRepository,
) : ViewModel() {
    val access: StateFlow<InventoryAccess> = authRepository.session.map { session ->
        session?.let { accessFor(it) } ?: InventoryAccess()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryAccess())

    val categories: StateFlow<List<InventoryCategoryEntity>> = authRepository.session.flatMapLatest { session ->
        val farmId = session?.farm?.id ?: return@flatMapLatest flowOf(emptyList())
        inventoryRepository.observeCategories(farmId, includeInactive = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    suspend fun loadItem(itemId: String): InventoryItemEntity? {
        val farmId = authRepository.session.value?.farm?.id ?: return null
        return inventoryRepository.getItem(farmId, itemId)
    }

    fun save(
        itemId: String?,
        categoryId: String,
        name: String,
        baseUnit: String,
        reorderLevel: String,
        notes: String?,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            val session = authRepository.session.value ?: return@launch
            if (!InventoryPermissions.canEdit(session)) {
                _error.value = "No permission to edit inventory"
                return@launch
            }
            try {
                val existing = itemId?.let { inventoryRepository.getItem(session.farm.id, it) }
                inventoryRepository.saveItem(
                    farmId = session.farm.id,
                    userId = session.user.id,
                    id = itemId,
                    categoryId = categoryId,
                    name = name,
                    baseUnit = baseUnit,
                    reorderLevel = reorderLevel,
                    notes = notes,
                    expectedVersion = existing?.serverVersion ?: 0L,
                )
                _error.value = null
                onDone()
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InventoryItemDetailViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val inventoryRepository: InventoryRepository,
) : ViewModel() {
    val access: StateFlow<InventoryAccess> = authRepository.session.map { session ->
        session?.let { accessFor(it) } ?: InventoryAccess()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryAccess())

    fun itemFlow(itemId: String) = authRepository.session.flatMapLatest { session ->
        val farmId = session?.farm?.id ?: return@flatMapLatest flowOf<InventoryItemEntity?>(null)
        inventoryRepository.observeItems(farmId, includeInactive = true).map { list ->
            list.firstOrNull { it.id == itemId }
        }
    }

    fun movementsFlow(itemId: String) = authRepository.session.flatMapLatest { session ->
        val farmId = session?.farm?.id ?: return@flatMapLatest flowOf(emptyList())
        inventoryRepository.observeMovements(farmId, itemId)
    }

    fun onHandFlow(itemId: String) = authRepository.session.flatMapLatest { session ->
        val farmId = session?.farm?.id ?: return@flatMapLatest flowOf("0.000000")
        inventoryRepository.observeItemsWithOnHand(farmId, includeInactive = true).map { rows ->
            rows.firstOrNull { it.item.id == itemId }?.onHand ?: "0.000000"
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InventoryReceiveViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val inventoryRepository: InventoryRepository,
) : ViewModel() {
    val access: StateFlow<InventoryAccess> = authRepository.session.map { session ->
        session?.let { accessFor(it) } ?: InventoryAccess()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryAccess())

    val items: StateFlow<List<InventoryItemEntity>> = authRepository.session.flatMapLatest { session ->
        val farmId = session?.farm?.id ?: return@flatMapLatest flowOf(emptyList())
        inventoryRepository.observeItems(farmId, includeInactive = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    val units: List<String> = InventoryUnits.ALL

    fun farmToday(): String =
        com.dairyfarm.app.domain.FarmDates.today(authRepository.session.value?.farm?.timezone)

    fun saveReceipt(
        itemId: String,
        businessDate: String,
        entryQty: String,
        entryUnit: String,
        unitCost: String?,
        supplier: String?,
        notes: String?,
        linkedExpenseId: String?,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            val session = authRepository.session.value ?: return@launch
            if (!InventoryPermissions.canEdit(session)) {
                _error.value = "No permission"
                return@launch
            }
            try {
                inventoryRepository.recordMovement(
                    farmId = session.farm.id,
                    userId = session.user.id,
                    itemId = itemId,
                    movementType = "RECEIPT",
                    businessDate = businessDate,
                    entryQty = entryQty,
                    entryUnit = entryUnit,
                    unitCost = unitCost,
                    supplier = supplier,
                    notes = notes,
                    linkedExpenseId = linkedExpenseId,
                )
                _error.value = null
                onDone()
            } catch (e: Exception) {
                _error.value = when (e.message) {
                    "insufficient_stock" -> "Would reduce stock below zero"
                    else -> e.message ?: "Could not save receipt"
                }
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InventoryAdjustViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val inventoryRepository: InventoryRepository,
) : ViewModel() {
    val access: StateFlow<InventoryAccess> = authRepository.session.map { session ->
        session?.let { accessFor(it) } ?: InventoryAccess()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryAccess())

    val items: StateFlow<List<InventoryItemEntity>> = authRepository.session.flatMapLatest { session ->
        val farmId = session?.farm?.id ?: return@flatMapLatest flowOf(emptyList())
        inventoryRepository.observeItems(farmId, includeInactive = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun farmToday(): String =
        com.dairyfarm.app.domain.FarmDates.today(authRepository.session.value?.farm?.timezone)

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    val units: List<String> = InventoryUnits.ALL

    fun saveAdjust(
        itemId: String,
        movementType: String,
        businessDate: String,
        entryQty: String,
        entryUnit: String,
        sign: String,
        notes: String?,
        onDone: () -> Unit,
    ) {
        viewModelScope.launch {
            val session = authRepository.session.value ?: return@launch
            if (!InventoryPermissions.canAdjust(session)) {
                _error.value = "No permission to adjust stock"
                return@launch
            }
            try {
                inventoryRepository.recordMovement(
                    farmId = session.farm.id,
                    userId = session.user.id,
                    itemId = itemId,
                    movementType = movementType,
                    businessDate = businessDate,
                    entryQty = entryQty,
                    entryUnit = entryUnit,
                    sign = sign,
                    notes = notes,
                )
                _error.value = null
                onDone()
            } catch (e: Exception) {
                _error.value = when (e.message) {
                    "insufficient_stock" -> "Not enough on-hand for this movement"
                    else -> e.message ?: "Could not save adjustment"
                }
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InventoryCategoriesViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val inventoryRepository: InventoryRepository,
) : ViewModel() {
    val access: StateFlow<InventoryAccess> = authRepository.session.map { session ->
        session?.let { accessFor(it) } ?: InventoryAccess()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryAccess())

    val categories: StateFlow<List<InventoryCategoryEntity>> = authRepository.session.flatMapLatest { session ->
        val farmId = session?.farm?.id ?: return@flatMapLatest flowOf(emptyList())
        viewModelScope.launch { inventoryRepository.ensureDefaultCategories(farmId) }
        inventoryRepository.observeCategories(farmId, includeInactive = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun addCategory(name: String) {
        viewModelScope.launch {
            val session = authRepository.session.value ?: return@launch
            if (!InventoryPermissions.canEdit(session)) {
                _error.value = "No permission"
                return@launch
            }
            try {
                inventoryRepository.upsertCategory(
                    farmId = session.farm.id,
                    name = name,
                    sortOrder = 100,
                )
                _error.value = null
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }
}
