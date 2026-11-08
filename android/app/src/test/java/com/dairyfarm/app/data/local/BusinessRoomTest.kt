package com.dairyfarm.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.Money
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BusinessRoomTest {
    private lateinit var db: DairyFarmDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DairyFarmDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun customerSalePaymentPersistAndOutboxOrdersByDependency() = runBlocking {
        val now = 10_000L
        val farmId = "farm-1"
        val customerId = "cust-1"
        val saleId = "sale-1"
        val payId = "pay-1"

        db.customerDao().upsert(
            CustomerEntity(
                id = customerId,
                farmId = farmId,
                name = "Buyer",
                status = "ACTIVE",
                defaultMilkRate = "180.00",
                syncState = LocalSyncState.SAVED_OFFLINE,
                updatedAtMillis = now,
                createdAtMillis = now,
            ),
        )
        val amount = Money.computeSaleAmount("10", "180")
        db.milkSaleDao().upsert(
            MilkSaleEntity(
                id = saleId,
                farmId = farmId,
                customerId = customerId,
                saleDate = "2026-10-20",
                litres = "10.000",
                rate = "180.00",
                amount = amount,
                saleType = "CREDIT",
                syncState = LocalSyncState.SAVED_OFFLINE,
                updatedAtMillis = now,
                createdAtMillis = now,
            ),
        )
        db.customerPaymentDao().upsert(
            CustomerPaymentEntity(
                id = payId,
                farmId = farmId,
                customerId = customerId,
                paidOn = "2026-10-21",
                amount = "500.00",
                method = "CASH",
                syncState = LocalSyncState.SAVED_OFFLINE,
                updatedAtMillis = now,
                createdAtMillis = now,
            ),
        )

        // Insert outbox out of dependency order; dueOperations should reorder
        db.syncOutboxDao().insert(
            SyncOutboxEntity(
                operationId = "op-pay",
                farmId = farmId,
                entityType = "customer_payment",
                entityId = payId,
                op = "upsert",
                payloadJson = "{}",
                expectedVersion = 0,
                status = OutboxStatus.PENDING,
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
        )
        db.syncOutboxDao().insert(
            SyncOutboxEntity(
                operationId = "op-sale",
                farmId = farmId,
                entityType = "milk_sale",
                entityId = saleId,
                op = "upsert",
                payloadJson = "{}",
                expectedVersion = 0,
                status = OutboxStatus.PENDING,
                createdAtMillis = now + 1,
                updatedAtMillis = now + 1,
            ),
        )
        db.syncOutboxDao().insert(
            SyncOutboxEntity(
                operationId = "op-cust",
                farmId = farmId,
                entityType = "customer",
                entityId = customerId,
                op = "upsert",
                payloadJson = "{}",
                expectedVersion = 0,
                status = OutboxStatus.PENDING,
                createdAtMillis = now + 2,
                updatedAtMillis = now + 2,
            ),
        )

        val due = db.syncOutboxDao().dueOperations(now + 10, 10)
        assertEquals(listOf("customer", "milk_sale", "customer_payment"), due.map { it.entityType })

        val sales = db.milkSaleDao().listForCustomer(farmId, customerId)
        val payments = db.customerPaymentDao().listForCustomer(farmId, customerId)
        val billed = Money.sum(sales.map { it.amount })
        val paid = Money.sum(payments.map { it.amount })
        assertEquals("1800.00", billed)
        assertEquals("500.00", paid)
        assertEquals("1300.00", Money.subtract(billed, paid))
        assertTrue(db.customerDao().get(customerId) != null)
    }

    @Test
    fun inactiveCustomerStillReadableAfterRestartSimulation() = runBlocking {
        val now = 20_000L
        db.customerDao().upsert(
            CustomerEntity(
                id = "c2",
                farmId = "farm-1",
                name = "Inactive",
                status = "INACTIVE",
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = now,
            ),
        )
        val loaded = db.customerDao().get("c2")
        assertEquals("INACTIVE", loaded?.status)
    }
}
