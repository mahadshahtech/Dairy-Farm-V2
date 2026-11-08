package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceCalculatorTest {
    @Test
    fun billedExcludesVoidedAndPaymentsAreNotRevenue() {
        val sales = listOf(
            sale("s1", "2026-10-01", "1000.00", "10.000", voided = false),
            sale("s2", "2026-10-01", "500.00", "5.000", voided = true),
        )
        val payments = listOf(
            payment("p1", "2026-10-02", "400.00"),
        )
        val expenses = listOf(
            expense("e1", "2026-10-03", "300.00"),
        )
        val snap = FinanceCalculator.compute(
            fromDate = "2026-10-01",
            toDate = "2026-10-31",
            sales = sales,
            payments = payments,
            expenses = expenses,
            allSales = sales,
            allPayments = payments,
        )
        assertEquals("1000.00", snap.billedRevenue)
        assertEquals("400.00", snap.paymentsCollected)
        assertEquals("600.00", snap.outstandingReceivables)
        assertEquals("300.00", snap.operatingExpenses)
        assertEquals("700.00", snap.operatingProfit)
        assertEquals("30.00", snap.costPerLitreSold)
        assertEquals("0.000", snap.litresProduced)
        assertNull(snap.costPerLitreProduced)
        assertEquals("100.00", snap.netCashMovementEstimate)
    }

    @Test
    fun zeroLitresAndZeroRevenueHandled() {
        val snap = FinanceCalculator.compute(
            fromDate = "2026-01-01",
            toDate = "2026-01-31",
            sales = emptyList(),
            payments = emptyList(),
            expenses = listOf(expense("e1", "2026-01-05", "50.00")),
            allSales = emptyList(),
            allPayments = emptyList(),
        )
        assertNull(snap.costPerLitreSold)
        assertNull(snap.profitMarginPercent)
        assertEquals("-50.00", snap.operatingProfit)
        assertTrue(!snap.isProvisional)
    }

    @Test
    fun profitMarginAndPartialPayments() {
        val sales = listOf(sale("s1", "2026-10-01", "1000.00", "20.000", voided = false))
        val payments = listOf(payment("p1", "2026-10-05", "250.00"))
        val expenses = listOf(expense("e1", "2026-10-02", "200.00"))
        val snap = FinanceCalculator.compute(
            fromDate = "2026-10-01",
            toDate = "2026-10-31",
            sales = sales,
            payments = payments,
            expenses = expenses,
            allSales = sales,
            allPayments = payments,
        )
        assertEquals("80.00", snap.profitMarginPercent)
        assertEquals("750.00", snap.outstandingReceivables)
        assertEquals("10.00", snap.costPerLitreSold)
        assertEquals(
            listOf(
                LocalExpenseCategoryTotal("cat", "Feed", "200.00", 1),
            ),
            FinanceCalculator.expenseBreakdownByCategory(
                expenses,
                mapOf("cat" to "Feed"),
                "2026-10-01",
                "2026-10-31",
            ),
        )
    }

    @Test
    fun provisionalWhenOfflinePending() {
        val sales = listOf(
            sale("s1", "2026-10-01", "100.00", "1.000", voided = false)
                .copy(syncState = LocalSyncState.SAVED_OFFLINE),
        )
        val snap = FinanceCalculator.compute(
            fromDate = "2026-10-01",
            toDate = "2026-10-31",
            sales = sales,
            payments = emptyList(),
            expenses = emptyList(),
            allSales = sales,
            allPayments = emptyList(),
        )
        assertTrue(snap.isProvisional)
        assertEquals(1, snap.pendingSaleCount)
    }

    private fun sale(
        id: String,
        date: String,
        amount: String,
        litres: String,
        voided: Boolean,
    ) = MilkSaleEntity(
        id = id,
        farmId = "f",
        customerId = "c",
        saleDate = date,
        litres = litres,
        rate = "100.00",
        amount = amount,
        saleType = "CREDIT",
        voided = voided,
        deleted = voided,
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )

    private fun payment(id: String, date: String, amount: String) = CustomerPaymentEntity(
        id = id,
        farmId = "f",
        customerId = "c",
        paidOn = date,
        amount = amount,
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )

    private fun expense(id: String, date: String, amount: String) = ExpenseEntity(
        id = id,
        farmId = "f",
        categoryId = "cat",
        expenseDate = date,
        description = "x",
        quantity = "1.000",
        unit = "u",
        rate = amount,
        amount = amount,
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )
}
