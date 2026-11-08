package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalStatementBuilderTest {
    @Test
    fun openingClosing_reconcile_withPartialPayment() {
        val customer = CustomerEntity(
            id = "c1",
            farmId = "f1",
            name = "Ali",
            phone = null,
            address = null,
            notes = null,
            status = "ACTIVE",
            defaultMilkRate = null,
            serverVersion = 1,
            deleted = false,
            syncState = LocalSyncState.SYNCED,
            updatedAtMillis = 1,
            createdAtMillis = 1,
        )
        val sales = listOf(
            sale("s0", "2026-09-01", "10.000", "100.00", "1000.00"),
            sale("s1", "2026-10-05", "20.000", "100.00", "2000.00"),
        )
        val payments = listOf(
            pay("p0", "2026-09-10", "400.00"),
        )
        val stmt = LocalStatementBuilder.build(
            farmName = "Test Farm",
            customer = customer,
            sales = sales,
            payments = payments,
            fromDate = "2026-10-01",
            toDate = "2026-10-31",
            provisional = true,
        )
        assertEquals("600.00", stmt.openingBalance)
        assertEquals("2000.00", stmt.totalBilled)
        assertEquals("0.00", stmt.totalCollected)
        assertEquals("2600.00", stmt.closingBalance)
        assertTrue(stmt.reconciliationOk)
        assertTrue(stmt.provisional)
    }

    private fun sale(
        id: String,
        date: String,
        litres: String,
        rate: String,
        amount: String,
    ) = MilkSaleEntity(
        id = id,
        farmId = "f1",
        customerId = "c1",
        saleDate = date,
        litres = litres,
        rate = rate,
        amount = amount,
        saleType = "CREDIT",
        notes = null,
        serverVersion = 1,
        voided = false,
        deleted = false,
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )

    private fun pay(id: String, date: String, amount: String) = CustomerPaymentEntity(
        id = id,
        farmId = "f1",
        customerId = "c1",
        milkSaleId = null,
        paidOn = date,
        amount = amount,
        method = "CASH",
        notes = null,
        serverVersion = 1,
        voided = false,
        deleted = false,
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )
}
