package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import java.math.BigDecimal
import java.math.RoundingMode

data class LocalFinanceSnapshot(
    val fromDate: String,
    val toDate: String,
    val billedRevenue: String,
    val paymentsCollected: String,
    val outstandingReceivables: String,
    val operatingExpenses: String,
    val operatingProfit: String,
    val profitMarginPercent: String?,
    val litresSold: String,
    /** Cost per litre sold = operating expenses ÷ litres sold (not production). */
    val costPerLitreSold: String?,
    val litresProduced: String,
    /** Operating expenses ÷ litres produced (operational ratio, not full livestock cost accounting). */
    val costPerLitreProduced: String?,
    val netCashMovementEstimate: String,
    val pendingSaleCount: Int,
    val pendingExpenseCount: Int,
    val isProvisional: Boolean,
)

data class LocalExpenseCategoryTotal(
    val categoryId: String,
    val categoryName: String,
    val totalAmount: String,
    val count: Int,
)

object FinanceCalculator {
    fun costPerLitreSold(operatingExpenses: String, litresSold: String): String? {
        if (Money.parseVolume(litresSold) <= java.math.BigDecimal.ZERO) return null
        return Money.money2(
            Money.parse(operatingExpenses)
                .divide(Money.parseVolume(litresSold), 2, java.math.RoundingMode.HALF_UP),
        )
    }

    fun costPerLitreProduced(operatingExpenses: String, litresProduced: String): String? =
        costPerLitreSold(operatingExpenses, litresProduced)

    fun expenseBreakdownByCategory(
        expenses: List<ExpenseEntity>,
        categoryNames: Map<String, String>,
        fromDate: String,
        toDate: String,
    ): List<LocalExpenseCategoryTotal> {
        val period = expenses.filter {
            !it.voided && !it.deleted && it.expenseDate >= fromDate && it.expenseDate <= toDate
        }
        return period
            .groupBy { it.categoryId }
            .map { (categoryId, rows) ->
                LocalExpenseCategoryTotal(
                    categoryId = categoryId,
                    categoryName = categoryNames[categoryId] ?: "Unknown",
                    totalAmount = Money.sum(rows.map { it.amount }),
                    count = rows.size,
                )
            }
            .sortedByDescending { Money.parse(it.totalAmount) }
    }

    fun compute(
        fromDate: String,
        toDate: String,
        sales: List<MilkSaleEntity>,
        payments: List<CustomerPaymentEntity>,
        expenses: List<ExpenseEntity>,
        allSales: List<MilkSaleEntity>,
        allPayments: List<CustomerPaymentEntity>,
        productions: List<MilkProductionEntity> = emptyList(),
    ): LocalFinanceSnapshot {
        val periodSales = sales.filter {
            !it.voided && !it.deleted && it.saleDate >= fromDate && it.saleDate <= toDate
        }
        val periodPayments = payments.filter {
            !it.voided && !it.deleted && it.paidOn >= fromDate && it.paidOn <= toDate
        }
        val periodExpenses = expenses.filter {
            !it.voided && !it.deleted && it.expenseDate >= fromDate && it.expenseDate <= toDate
        }
        val periodProd = productions.filter {
            !it.voided && !it.deleted && it.productionDate >= fromDate && it.productionDate <= toDate
        }

        val billed = Money.sum(periodSales.map { it.amount })
        val litres = Money.sumVolumes(periodSales.map { it.litres })
        val litresProduced = Money.sumVolumes(periodProd.map { it.litres })
        val paid = Money.sum(periodPayments.map { it.amount })
        val exp = Money.sum(periodExpenses.map { it.amount })
        val profit = Money.subtract(billed, exp)
        val cashEst = Money.subtract(paid, exp)

        val allTimeBilled = Money.sum(allSales.filter { !it.voided && !it.deleted }.map { it.amount })
        val allTimePaid = Money.sum(allPayments.filter { !it.voided && !it.deleted }.map { it.amount })
        val outstanding = Money.subtract(allTimeBilled, allTimePaid)

        val margin = if (Money.compare(billed, "0.00") > 0) {
            Money.parse(profit)
                .multiply(BigDecimal("100"))
                .divide(Money.parse(billed), 2, RoundingMode.HALF_UP)
                .toPlainString()
        } else {
            null
        }

        val costPerL = costPerLitreSold(exp, litres)
        val costPerLProduced = costPerLitreProduced(exp, litresProduced)

        val pendingSales = periodSales.count {
            it.syncState.name == "SAVED_OFFLINE" || it.syncState.name == "NEEDS_ATTENTION"
        }
        val pendingExpenses = periodExpenses.count {
            it.syncState.name == "SAVED_OFFLINE" || it.syncState.name == "NEEDS_ATTENTION"
        }

        return LocalFinanceSnapshot(
            fromDate = fromDate,
            toDate = toDate,
            billedRevenue = billed,
            paymentsCollected = paid,
            outstandingReceivables = outstanding,
            operatingExpenses = exp,
            operatingProfit = profit,
            profitMarginPercent = margin,
            litresSold = litres,
            costPerLitreSold = costPerL,
            litresProduced = litresProduced,
            costPerLitreProduced = costPerLProduced,
            netCashMovementEstimate = cashEst,
            pendingSaleCount = pendingSales,
            pendingExpenseCount = pendingExpenses,
            isProvisional = pendingSales > 0 || pendingExpenses > 0,
        )
    }
}
