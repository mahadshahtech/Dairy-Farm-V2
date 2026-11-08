package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.domain.FarmDates
import com.dairyfarm.app.domain.FinanceCalculator
import com.dairyfarm.app.domain.LocalExpenseCategoryTotal
import com.dairyfarm.app.domain.LocalFinanceSnapshot
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FinanceRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val financeApi: FinanceApi,
) {
    fun farmToday(farmTimezone: String?): String = FarmDates.today(farmTimezone)
    suspend fun localSnapshot(farmId: String, fromDate: String, toDate: String): LocalFinanceSnapshot {
        val db = dbManager.dbForFarm(farmId)
        val sales = db.milkSaleDao().listInRange(farmId, "0000-01-01", "9999-12-31")
        val periodSales = db.milkSaleDao().listInRange(farmId, fromDate, toDate)
        val expenses = db.expenseDao().listInRange(farmId, fromDate, toDate)
        val customers = db.customerDao().listAll(farmId)
        val allPayments = customers.flatMap {
            db.customerPaymentDao().listForCustomer(farmId, it.id)
        }
        val productions = db.milkProductionDao().listInRange(farmId, fromDate, toDate)
        return FinanceCalculator.compute(
            fromDate = fromDate,
            toDate = toDate,
            sales = periodSales,
            payments = allPayments,
            expenses = expenses,
            allSales = sales,
            allPayments = allPayments,
            productions = productions,
        )
    }

    suspend fun localBreakdown(
        farmId: String,
        fromDate: String,
        toDate: String,
    ): List<LocalExpenseCategoryTotal> {
        val db = dbManager.dbForFarm(farmId)
        val expenses = db.expenseDao().listInRange(farmId, fromDate, toDate)
        val names = db.expenseCategoryDao().listAll(farmId).associate { it.id to it.name }
        return FinanceCalculator.expenseBreakdownByCategory(expenses, names, fromDate, toDate)
    }

    suspend fun localMonth(farmId: String, yearMonth: YearMonth): LocalFinanceSnapshot {
        val from = yearMonth.atDay(1).toString()
        val to = yearMonth.atEndOfMonth().toString()
        return localSnapshot(farmId, from, to)
    }

    suspend fun localDay(farmId: String, date: String): LocalFinanceSnapshot =
        localSnapshot(farmId, date, date)

    /** @deprecated Prefer [localDay] with farm-timezone today from [farmToday]. */
    suspend fun localToday(farmId: String, farmTimezone: String? = null): LocalFinanceSnapshot {
        val today = farmToday(farmTimezone)
        return localDay(farmId, today)
    }

    suspend fun fetchDashboard(date: String? = null): Map<String, Any?>? =
        runCatching { financeApi.dashboard(date) }.getOrNull()

    suspend fun fetchDaily(date: String? = null): Map<String, Any?>? =
        runCatching { financeApi.daily(date) }.getOrNull()

    suspend fun fetchPnl(yearMonth: String?, from: String?, to: String?): Map<String, Any?>? =
        runCatching { financeApi.pnl(yearMonth, from, to) }.getOrNull()

    suspend fun fetchTrends(months: Int = 6): Map<String, Any?>? =
        runCatching { financeApi.trends(months) }.getOrNull()

    suspend fun fetchBreakdown(from: String, to: String): Map<String, Any?>? =
        runCatching { financeApi.expensesBreakdown(from, to) }.getOrNull()
}
