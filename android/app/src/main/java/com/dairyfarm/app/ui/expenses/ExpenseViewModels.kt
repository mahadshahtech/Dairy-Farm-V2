package com.dairyfarm.app.ui.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.auth.SessionSnapshot
import com.dairyfarm.app.data.local.entity.ExpenseCategoryEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
import com.dairyfarm.app.data.sync.ExpenseRepository
import com.dairyfarm.app.data.sync.ExpenseTotals
import com.dairyfarm.app.domain.Money
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ExpenseHubUiState(
    val loading: Boolean = true,
    val todayAmount: String = "0.00",
    val todayCount: Int = 0,
    val monthAmount: String = "0.00",
    val monthCount: Int = 0,
    val topCategories: List<Pair<String, String>> = emptyList(),
    val recent: List<ExpenseEntity> = emptyList(),
    val categoryNames: Map<String, String> = emptyMap(),
    val currencyCode: String = "PKR",
    val canExportReports: Boolean = false,
    val canManageCategories: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class ExpenseHubViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ExpenseHubUiState())
    val state: StateFlow<ExpenseHubUiState> = _state

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val session = authRepository.session.value
            if (session == null) {
                _state.value = ExpenseHubUiState(loading = false, error = "Not signed in")
                return@launch
            }
            val farmId = session.farm.id
            val canManage = session.membership.role == "OWNER" ||
                session.membership.permissions?.get("expenseCategoriesEdit") == true
            val canExport = session.membership.role == "OWNER" ||
                session.membership.permissions?.get("reportsExport") == true
            val currency = session.farm.currencyCode ?: "PKR"
            try {
                // Local seed only first — never block the hub on network category sync.
                expenseRepository.ensureLocalCategories(farmId)
                publishHubTotals(
                    farmId = farmId,
                    currencyCode = currency,
                    canExportReports = canExport,
                    canManageCategories = canManage,
                )
                // Background reconcile; refresh UI when remote categories arrive.
                try {
                    expenseRepository.syncRemoteCategories(farmId, canManage)
                    publishHubTotals(
                        farmId = farmId,
                        currencyCode = currency,
                        canExportReports = canExport,
                        canManageCategories = canManage,
                    )
                } catch (_: Exception) {
                    // Offline / timeout — local figures already shown
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = e.message ?: "Could not load expenses",
                )
            }
        }
    }

    private suspend fun publishHubTotals(
        farmId: String,
        currencyCode: String,
        canExportReports: Boolean,
        canManageCategories: Boolean,
    ) {
        val today = LocalDate.now().toString()
        val ym = YearMonth.now()
        val todayTotals = expenseRepository.totalsInRange(farmId, today, today)
        val monthTotals = expenseRepository.totalsInRange(
            farmId,
            ym.atDay(1).toString(),
            ym.atEndOfMonth().toString(),
        )
        val cats = expenseRepository.observeCategories(farmId, includeInactive = true)
            .first()
            .associate { it.id to it.name }
        val recent = expenseRepository.observeExpenses(
            farmId,
            "",
            ym.atDay(1).toString(),
            ym.atEndOfMonth().toString(),
            "",
        ).first().take(5)
        val top = monthTotals.byCategory.entries
            .sortedByDescending { it.value.toDoubleOrNull() ?: 0.0 }
            .take(4)
            .map { (id, amt) -> (cats[id] ?: "Category") to amt }
        _state.value = ExpenseHubUiState(
            loading = false,
            todayAmount = todayTotals.totalAmount,
            todayCount = todayTotals.count,
            monthAmount = monthTotals.totalAmount,
            monthCount = monthTotals.count,
            topCategories = top,
            recent = recent,
            categoryNames = cats,
            currencyCode = currencyCode,
            canExportReports = canExportReports,
            canManageCategories = canManageCategories,
        )
    }
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class ExpensesListViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val categoryId = MutableStateFlow("")
    private val fromDate = MutableStateFlow(LocalDate.now().toString())
    private val toDate = MutableStateFlow(LocalDate.now().toString())

    val uiState: StateFlow<ExpensesListUiState> = combine(
        authRepository.session,
        query,
        categoryId,
        fromDate,
        toDate,
    ) { session, q, cat, from, to ->
        ExpenseFilter(session?.farm?.id, q, cat, from, to, canManageCategories(session))
    }.flatMapLatest { filter ->
        val farmId = filter.farmId ?: return@flatMapLatest flowOf(ExpensesListUiState())
        viewModelScope.launch {
            expenseRepository.ensureCategories(farmId, filter.canManageCategories)
        }
        combine(
            expenseRepository.observeExpenses(
                farmId,
                filter.categoryId,
                filter.fromDate,
                filter.toDate,
                filter.query,
            ),
            expenseRepository.observeCategories(farmId, includeInactive = true),
        ) { expenses, categories ->
            ExpensesListUiState(
                expenses = expenses,
                categories = categories.associateBy { it.id },
                query = filter.query,
                categoryId = filter.categoryId,
                fromDate = filter.fromDate,
                toDate = filter.toDate,
                farmId = farmId,
                canManageCategories = filter.canManageCategories,
                totals = ExpenseTotals(
                    totalAmount = Money.sum(expenses.map { it.amount }),
                    count = expenses.size,
                    byCategory = emptyMap(),
                ),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpensesListUiState())

    fun setQuery(v: String) { query.value = v }
    fun setCategory(v: String) { categoryId.value = v }
    fun setFrom(v: String) { fromDate.value = v }
    fun setTo(v: String) { toDate.value = v }

    fun voidExpense(id: String) {
        val farmId = uiState.value.farmId ?: return
        viewModelScope.launch { expenseRepository.voidExpenseOffline(farmId, id) }
    }

    private fun canManageCategories(session: SessionSnapshot?): Boolean {
        if (session == null) return false
        if (session.membership.role == "OWNER") return true
        return session.membership.permissions?.get("expenseCategoriesEdit") == true
    }
}

private data class ExpenseFilter(
    val farmId: String?,
    val query: String,
    val categoryId: String,
    val fromDate: String,
    val toDate: String,
    val canManageCategories: Boolean,
)

data class ExpensesListUiState(
    val expenses: List<ExpenseEntity> = emptyList(),
    val categories: Map<String, ExpenseCategoryEntity> = emptyMap(),
    val query: String = "",
    val categoryId: String = "",
    val fromDate: String = LocalDate.now().toString(),
    val toDate: String = LocalDate.now().toString(),
    val farmId: String? = null,
    val canManageCategories: Boolean = false,
    val totals: ExpenseTotals = ExpenseTotals("0.00", 0, emptyMap()),
)

@HiltViewModel
class ExpenseFormViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved
    private val _categories = MutableStateFlow<List<ExpenseCategoryEntity>>(emptyList())
    val categories: StateFlow<List<ExpenseCategoryEntity>> = _categories

    fun farmToday(): String =
        com.dairyfarm.app.domain.FarmDates.today(authRepository.session.value?.farm?.timezone)

    fun load() {
        val session = authRepository.session.value ?: return
        viewModelScope.launch {
            val canManage = session.membership.role == "OWNER" ||
                session.membership.permissions?.get("expenseCategoriesEdit") == true
            expenseRepository.ensureCategories(session.farm.id, canManage)
            expenseRepository.observeCategories(session.farm.id, includeInactive = false)
                .collect { _categories.value = it }
        }
    }

    suspend fun loadExpense(id: String?): ExpenseEntity? {
        val farmId = authRepository.session.value?.farm?.id ?: return null
        return if (id != null) expenseRepository.getExpense(farmId, id) else null
    }

    fun computeAmount(qty: String, rate: String): String = try {
        Money.computeSaleAmount(qty, rate)
    } catch (_: Exception) {
        "—"
    }

    fun save(
        id: String?,
        categoryId: String,
        expenseDate: String,
        description: String,
        quantity: String,
        unit: String,
        rate: String,
        notes: String,
        receiptPath: String?,
        expectedVersion: Long,
    ) {
        val session = authRepository.session.value ?: return
        viewModelScope.launch {
            try {
                _error.value = null
                expenseRepository.saveExpenseOffline(
                    farmId = session.farm.id,
                    userId = session.user.id,
                    id = id,
                    categoryId = categoryId,
                    expenseDate = expenseDate,
                    description = description,
                    quantity = quantity,
                    unit = unit,
                    rate = rate,
                    notes = notes.ifBlank { null },
                    receiptSourcePath = receiptPath,
                    expectedVersion = expectedVersion,
                )
                _saved.value = true
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not save expense"
            }
        }
    }
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseDetailViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {
    private val expenseId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ExpenseDetailUiState> = combine(
        authRepository.session,
        expenseId,
    ) { session, id -> session?.farm?.id to id }
        .flatMapLatest { (farmId, id) ->
            if (farmId == null || id == null) flowOf(ExpenseDetailUiState())
            else flow {
                val expense = expenseRepository.getExpense(farmId, id)
                val category = expense?.let { expenseRepository.getCategory(farmId, it.categoryId) }
                emit(ExpenseDetailUiState(expense, category, farmId))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpenseDetailUiState())

    fun setId(id: String) { expenseId.value = id }

    fun void() {
        val farmId = uiState.value.farmId ?: return
        val id = expenseId.value ?: return
        viewModelScope.launch { expenseRepository.voidExpenseOffline(farmId, id) }
    }
}

data class ExpenseDetailUiState(
    val expense: ExpenseEntity? = null,
    val category: ExpenseCategoryEntity? = null,
    val farmId: String? = null,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {
    val uiState: StateFlow<CategoriesUiState> = authRepository.session
        .flatMapLatest { session ->
            val farmId = session?.farm?.id ?: return@flatMapLatest flowOf(CategoriesUiState())
            val canManage = session.membership.role == "OWNER" ||
                session.membership.permissions?.get("expenseCategoriesEdit") == true
            viewModelScope.launch { expenseRepository.ensureCategories(farmId, canManage) }
            expenseRepository.observeCategories(farmId, includeInactive = true).map {
                CategoriesUiState(it, farmId, canManage)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    fun save(id: String?, name: String, status: String, sortOrder: Int, version: Long) {
        val farmId = uiState.value.farmId ?: return
        viewModelScope.launch {
            expenseRepository.upsertCategoryOffline(farmId, id, name, status, sortOrder, version)
        }
    }

    fun deactivate(category: ExpenseCategoryEntity) {
        save(category.id, category.name, "INACTIVE", category.sortOrder, category.serverVersion)
    }
}

data class CategoriesUiState(
    val categories: List<ExpenseCategoryEntity> = emptyList(),
    val farmId: String? = null,
    val canManage: Boolean = false,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class MonthlyExpensesViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val expenseRepository: ExpenseRepository,
) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.now())

    val uiState: StateFlow<MonthlyExpensesUiState> = combine(
        authRepository.session,
        month,
    ) { session, ym -> session?.farm?.id to ym }
        .flatMapLatest { (farmId, ym) ->
            if (farmId == null) flowOf(MonthlyExpensesUiState())
            else combine(
                expenseRepository.observeCategories(farmId, includeInactive = true),
                flow {
                    val from = ym.atDay(1).toString()
                    val to = ym.atEndOfMonth().toString()
                    emit(expenseRepository.totalsInRange(farmId, from, to))
                },
            ) { cats, totals ->
                MonthlyExpensesUiState(
                    label = ym.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                    totals = totals,
                    categoryNames = cats.associate { it.id to it.name },
                    farmId = farmId,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthlyExpensesUiState())

    fun shift(delta: Long) { month.value = month.value.plusMonths(delta) }
}

data class MonthlyExpensesUiState(
    val label: String = "",
    val totals: ExpenseTotals = ExpenseTotals("0.00", 0, emptyMap()),
    val categoryNames: Map<String, String> = emptyMap(),
    val farmId: String? = null,
)
