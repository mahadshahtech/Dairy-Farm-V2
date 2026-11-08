package com.dairyfarm.app.ui.milk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import com.dairyfarm.app.data.sync.CustomerLedger
import com.dairyfarm.app.data.sync.CustomerRepository
import com.dairyfarm.app.data.sync.FinanceRepository
import com.dairyfarm.app.data.sync.MilkSaleRepository
import com.dairyfarm.app.data.sync.PaymentRepository
import com.dairyfarm.app.data.sync.SalesTotals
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

data class MilkHubUiState(
    val loading: Boolean = true,
    val todaySaleCount: Int = 0,
    val todayLitres: String = "0.000",
    val todayBilled: String = "0.00",
    val todayCashCollected: String = "0.00",
    val outstandingBalances: String = "0.00",
    val activeCustomers: Int = 0,
    val currencyCode: String = "PKR",
    val canExportReports: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class MilkHubViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val milkSaleRepository: MilkSaleRepository,
    private val customerRepository: CustomerRepository,
    private val financeRepository: FinanceRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(MilkHubUiState())
    val state: StateFlow<MilkHubUiState> = _state

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val session = authRepository.session.value
            if (session == null) {
                _state.value = MilkHubUiState(loading = false, error = "Not signed in")
                return@launch
            }
            _state.value = _state.value.copy(loading = true, error = null)
            try {
                val farmId = session.farm.id
                val today = LocalDate.now().toString()
                val totals = milkSaleRepository.totalsInRange(farmId, today, today)
                val daySales = milkSaleRepository.observeSales(farmId, "", today, today).first()
                val financeToday = financeRepository.localToday(farmId)
                val activeCount = customerRepository.observeActive(farmId).first().size
                val canExport = session.membership.role == "OWNER" ||
                    session.membership.permissions?.get("reportsExport") == true
                _state.value = MilkHubUiState(
                    loading = false,
                    todaySaleCount = daySales.size.coerceAtLeast(totals.count),
                    todayLitres = Money.sumVolumes(daySales.map { it.litres }),
                    todayBilled = Money.sum(daySales.map { it.amount }),
                    todayCashCollected = Money.sum(
                        daySales.filter { it.saleType == "CASH" }.map { it.amount },
                    ),
                    outstandingBalances = financeToday.outstandingReceivables,
                    activeCustomers = activeCount,
                    currencyCode = session.farm.currencyCode ?: "PKR",
                    canExportReports = canExport,
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = e.message)
            }
        }
    }
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class CustomersViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val customerRepository: CustomerRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val status = MutableStateFlow("ACTIVE")

    val uiState: StateFlow<CustomersUiState> = combine(
        authRepository.session,
        query,
        status,
    ) { session, q, st -> Triple(session?.farm?.id, q, st) }
        .flatMapLatest { (farmId, q, st) ->
            if (farmId == null) flowOf(CustomersUiState())
            else customerRepository.observeCustomers(farmId, st, q).map { list ->
                CustomersUiState(customers = list, query = q, status = st, farmId = farmId)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CustomersUiState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun setStatus(value: String) {
        status.value = value
    }

    fun deactivate(customerId: String) {
        val farmId = uiState.value.farmId ?: return
        viewModelScope.launch {
            customerRepository.deactivateOffline(farmId, customerId)
        }
    }
}

data class CustomersUiState(
    val customers: List<CustomerEntity> = emptyList(),
    val query: String = "",
    val status: String = "ACTIVE",
    val farmId: String? = null,
)

@HiltViewModel
class CustomerFormViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val customerRepository: CustomerRepository,
) : ViewModel() {
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved

    suspend fun load(customerId: String?): CustomerEntity? {
        val farmId = authRepository.session.value?.farm?.id ?: return null
        return if (customerId != null) customerRepository.get(farmId, customerId) else null
    }

    fun save(
        id: String?,
        name: String,
        phone: String,
        address: String,
        notes: String,
        status: String,
        defaultMilkRate: String,
        expectedVersion: Long,
    ) {
        val farmId = authRepository.session.value?.farm?.id ?: return
        viewModelScope.launch {
            try {
                _error.value = null
                customerRepository.upsertOffline(
                    farmId = farmId,
                    id = id,
                    name = name,
                    phone = phone.ifBlank { null },
                    address = address.ifBlank { null },
                    notes = notes.ifBlank { null },
                    status = status,
                    defaultMilkRate = defaultMilkRate.ifBlank { null },
                    expectedVersion = expectedVersion,
                )
                _saved.value = true
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not save customer"
            }
        }
    }
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class CustomerDetailViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val customerRepository: CustomerRepository,
    private val milkSaleRepository: MilkSaleRepository,
    private val paymentRepository: PaymentRepository,
) : ViewModel() {
    private val customerId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CustomerDetailUiState> = combine(
        authRepository.session,
        customerId,
    ) { session, id -> session?.farm?.id to id }
        .flatMapLatest { (farmId, id) ->
            if (farmId == null || id == null) {
                flowOf(CustomerDetailUiState())
            } else {
                combine(
                    milkSaleRepository.observeForCustomer(farmId, id),
                    paymentRepository.observeForCustomer(farmId, id),
                    flow { emit(customerRepository.get(farmId, id)) },
                ) { sales, payments, customer ->
                    val totalLitres = Money.sumVolumes(sales.map { it.litres })
                    val totalBilled = Money.sum(sales.map { it.amount })
                    val totalPaid = Money.sum(payments.map { it.amount })
                    CustomerDetailUiState(
                        customer = customer,
                        sales = sales,
                        payments = payments,
                        ledger = CustomerLedger(
                            totalLitres = totalLitres,
                            totalBilled = totalBilled,
                            totalPaid = totalPaid,
                            outstanding = Money.subtract(totalBilled, totalPaid),
                        ),
                        farmId = farmId,
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CustomerDetailUiState())

    fun setCustomerId(id: String) {
        customerId.value = id
    }
}

data class CustomerDetailUiState(
    val customer: CustomerEntity? = null,
    val sales: List<MilkSaleEntity> = emptyList(),
    val payments: List<CustomerPaymentEntity> = emptyList(),
    val ledger: CustomerLedger? = null,
    val farmId: String? = null,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class MilkSalesViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val milkSaleRepository: MilkSaleRepository,
    private val customerRepository: CustomerRepository,
) : ViewModel() {
    private val filterDate = MutableStateFlow(
        com.dairyfarm.app.domain.FarmDates.today(authRepository.session.value?.farm?.timezone),
    )
    private val customerFilter = MutableStateFlow("")

    fun farmToday(): String =
        com.dairyfarm.app.domain.FarmDates.today(authRepository.session.value?.farm?.timezone)

    val uiState: StateFlow<MilkSalesUiState> = combine(
        authRepository.session,
        filterDate,
        customerFilter,
    ) { session, date, customerId -> Triple(session?.farm?.id, date, customerId) }
        .flatMapLatest { (farmId, date, customerId) ->
            if (farmId == null) flowOf(MilkSalesUiState())
            else combine(
                milkSaleRepository.observeSales(farmId, customerId, date, date),
                customerRepository.observeActive(farmId),
            ) { sales, customers ->
                MilkSalesUiState(
                    sales = sales,
                    customers = customers.associateBy { it.id },
                    filterDate = date,
                    customerFilter = customerId,
                    farmId = farmId,
                    totals = SalesTotals(
                        totalLitres = Money.sumVolumes(sales.map { it.litres }),
                        totalBilled = Money.sum(sales.map { it.amount }),
                        count = sales.size,
                    ),
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MilkSalesUiState())

    fun setDate(date: String) {
        filterDate.value = date
    }

    fun setCustomerFilter(customerId: String) {
        customerFilter.value = customerId
    }

    fun voidSale(saleId: String) {
        val farmId = uiState.value.farmId ?: return
        viewModelScope.launch { milkSaleRepository.voidOffline(farmId, saleId) }
    }
}

data class MilkSalesUiState(
    val sales: List<MilkSaleEntity> = emptyList(),
    val customers: Map<String, CustomerEntity> = emptyMap(),
    val filterDate: String = LocalDate.now().toString(),
    val customerFilter: String = "",
    val farmId: String? = null,
    val totals: SalesTotals = SalesTotals("0.000", "0.00", 0),
)

@HiltViewModel
class MilkSaleFormViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val milkSaleRepository: MilkSaleRepository,
    private val customerRepository: CustomerRepository,
) : ViewModel() {
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved
    private val _customers = MutableStateFlow<List<CustomerEntity>>(emptyList())
    val customers: StateFlow<List<CustomerEntity>> = _customers

    fun farmToday(): String =
        com.dairyfarm.app.domain.FarmDates.today(authRepository.session.value?.farm?.timezone)

    fun loadCustomers() {
        val farmId = authRepository.session.value?.farm?.id ?: return
        viewModelScope.launch {
            customerRepository.observeActive(farmId).collect { _customers.value = it }
        }
    }

    suspend fun loadSale(saleId: String?): MilkSaleEntity? {
        val farmId = authRepository.session.value?.farm?.id ?: return null
        return if (saleId != null) milkSaleRepository.get(farmId, saleId) else null
    }

    suspend fun rateFor(customerId: String): String? {
        val session = authRepository.session.value ?: return null
        return customerRepository.effectiveRate(
            session.farm.id,
            customerId,
            session.farm.defaultMilkRate,
        )
    }

    fun save(
        id: String?,
        customerId: String,
        saleDate: String,
        litres: String,
        rate: String,
        saleType: String,
        notes: String,
        expectedVersion: Long,
    ) {
        val farmId = authRepository.session.value?.farm?.id ?: return
        viewModelScope.launch {
            try {
                _error.value = null
                milkSaleRepository.saveOffline(
                    farmId = farmId,
                    id = id,
                    customerId = customerId,
                    saleDate = saleDate,
                    litres = litres,
                    rate = rate,
                    saleType = saleType,
                    notes = notes.ifBlank { null },
                    expectedVersion = expectedVersion,
                )
                _saved.value = true
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not save sale"
            }
        }
    }

    fun computeAmount(litres: String, rate: String): String = try {
        Money.computeSaleAmount(litres, rate)
    } catch (_: Exception) {
        "—"
    }
}

data class CustomerMonthRow(
    val customerId: String,
    val name: String,
    val litres: String,
    val billed: String,
    val saleCount: Int,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class MonthlySalesViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val milkSaleRepository: MilkSaleRepository,
    private val customerRepository: CustomerRepository,
) : ViewModel() {
    private val month = MutableStateFlow(YearMonth.now())

    val uiState: StateFlow<MonthlySalesUiState> = combine(
        authRepository.session,
        month,
    ) { session, ym -> session?.farm?.id to ym }
        .flatMapLatest { (farmId, ym) ->
            if (farmId == null) {
                flowOf(MonthlySalesUiState())
            } else {
                flow {
                    val from = ym.atDay(1).toString()
                    val to = ym.atEndOfMonth().toString()
                    val totals = milkSaleRepository.totalsInRange(farmId, from, to)
                    val sales = milkSaleRepository.observeSales(farmId, "", from, to).first()
                    val customers = customerRepository.observeCustomers(farmId, "ALL", "").first()
                        .associateBy { it.id }
                    val byCustomer = sales.groupBy { it.customerId }.map { (cid, rows) ->
                        CustomerMonthRow(
                            customerId = cid,
                            name = customers[cid]?.name ?: "Customer",
                            litres = Money.sumVolumes(rows.map { it.litres }),
                            billed = Money.sum(rows.map { it.amount }),
                            saleCount = rows.size,
                        )
                    }.sortedByDescending { it.billed.toDoubleOrNull() ?: 0.0 }
                    val dailyBilled = mutableListOf<Float>()
                    var d = ym.atDay(1)
                    val end = ym.atEndOfMonth()
                    while (!d.isAfter(end)) {
                        val key = d.toString()
                        val daySum = sales.filter { it.saleDate == key }.sumOf {
                            it.amount.toDoubleOrNull() ?: 0.0
                        }
                        dailyBilled += daySum.toFloat()
                        d = d.plusDays(1)
                    }
                    emit(
                        MonthlySalesUiState(
                            yearMonth = ym,
                            label = ym.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                            totals = totals,
                            farmId = farmId,
                            byCustomer = byCustomer,
                            dailyBilled = dailyBilled,
                        ),
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthlySalesUiState())

    fun shiftMonth(delta: Long) {
        month.value = month.value.plusMonths(delta)
    }
}

data class MonthlySalesUiState(
    val yearMonth: YearMonth = YearMonth.now(),
    val label: String = "",
    val totals: SalesTotals = SalesTotals("0.000", "0.00", 0),
    val farmId: String? = null,
    val byCustomer: List<CustomerMonthRow> = emptyList(),
    val dailyBilled: List<Float> = emptyList(),
)

@HiltViewModel
class PaymentFormViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val paymentRepository: PaymentRepository,
    private val customerRepository: CustomerRepository,
) : ViewModel() {
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved
    private val _ledger = MutableStateFlow<CustomerLedger?>(null)
    val ledger: StateFlow<CustomerLedger?> = _ledger

    fun farmToday(): String =
        com.dairyfarm.app.domain.FarmDates.today(authRepository.session.value?.farm?.timezone)

    fun loadLedger(customerId: String) {
        val farmId = authRepository.session.value?.farm?.id ?: return
        viewModelScope.launch {
            _ledger.value = customerRepository.ledger(farmId, customerId)
        }
    }

    fun save(
        customerId: String,
        paidOn: String,
        amount: String,
        method: String,
        notes: String,
    ) {
        val farmId = authRepository.session.value?.farm?.id ?: return
        viewModelScope.launch {
            try {
                _error.value = null
                paymentRepository.recordOffline(
                    farmId = farmId,
                    customerId = customerId,
                    paidOn = paidOn,
                    amount = amount,
                    method = method,
                    notes = notes.ifBlank { null },
                )
                _saved.value = true
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not save payment"
            }
        }
    }
}
