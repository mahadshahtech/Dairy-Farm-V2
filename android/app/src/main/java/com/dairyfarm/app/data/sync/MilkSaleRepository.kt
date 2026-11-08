package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.Money
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

data class SalesTotals(
    val totalLitres: String,
    val totalBilled: String,
    val count: Int,
)

@Singleton
class MilkSaleRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    moshi: Moshi,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    suspend fun observeSales(
        farmId: String,
        customerId: String = "",
        fromDate: String = "",
        toDate: String = "",
    ): Flow<List<MilkSaleEntity>> =
        dbManager.dbForFarm(farmId).milkSaleDao()
            .observeFiltered(farmId, customerId, fromDate, toDate)

    suspend fun observeForCustomer(farmId: String, customerId: String): Flow<List<MilkSaleEntity>> =
        dbManager.dbForFarm(farmId).milkSaleDao().observeForCustomer(farmId, customerId)

    suspend fun get(farmId: String, saleId: String): MilkSaleEntity? =
        dbManager.dbForFarm(farmId).milkSaleDao().get(saleId)

    suspend fun totalsInRange(farmId: String, fromDate: String, toDate: String): SalesTotals {
        val sales = dbManager.dbForFarm(farmId).milkSaleDao().listInRange(farmId, fromDate, toDate)
        return SalesTotals(
            totalLitres = Money.sumVolumes(sales.map { it.litres }),
            totalBilled = Money.sum(sales.map { it.amount }),
            count = sales.size,
        )
    }

    suspend fun saveOffline(
        farmId: String,
        id: String? = null,
        customerId: String,
        saleDate: String,
        litres: String,
        rate: String,
        saleType: String,
        notes: String?,
        expectedVersion: Long = 0,
    ): MilkSaleEntity {
        val db = dbManager.dbForFarm(farmId)
        val customer = db.customerDao().get(customerId)
            ?: throw IllegalArgumentException("Select an existing customer")
        require(!customer.deleted) { "Customer was deleted" }
        if (id == null) {
            require(customer.status == "ACTIVE") {
                "Cannot create sales for inactive customers"
            }
        }
        require(saleType == "CASH" || saleType == "CREDIT") { "Invalid sale type" }
        val amount = Money.computeSaleAmount(litres, rate)
        val now = System.currentTimeMillis()
        val saleId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) get(farmId, id) else null
        val cashPaymentId =
            if (saleType == "CASH" && existing == null) UUID.randomUUID().toString() else existing?.linkedPaymentId

        val sale = MilkSaleEntity(
            id = saleId,
            farmId = farmId,
            customerId = customerId,
            saleDate = saleDate,
            litres = Money.volume3(Money.parseVolume(litres)),
            rate = Money.money2(Money.parse(rate)),
            amount = amount,
            saleType = saleType,
            notes = notes?.trim()?.ifBlank { null },
            linkedPaymentId = cashPaymentId,
            serverVersion = existing?.serverVersion ?: 0,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )

        val salePayload = mutableMapOf<String, Any?>(
            "customerId" to customerId,
            "saleDate" to saleDate,
            "litres" to sale.litres,
            "rate" to sale.rate,
            "saleType" to saleType,
            "notes" to sale.notes,
        )
        if (cashPaymentId != null && existing == null && saleType == "CASH") {
            salePayload["cashPaymentId"] = cashPaymentId
        }

        val outboxes = mutableListOf(
            SyncOutboxEntity(
                operationId = UUID.randomUUID().toString(),
                farmId = farmId,
                entityType = SyncEntities.MILK_SALE,
                entityId = saleId,
                op = "upsert",
                payloadJson = mapAdapter.toJson(salePayload),
                expectedVersion = if (existing == null) 0 else expectedVersion,
                status = OutboxStatus.PENDING,
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
        )

        var payment: CustomerPaymentEntity? = null
        if (cashPaymentId != null && existing == null && saleType == "CASH") {
            payment = CustomerPaymentEntity(
                id = cashPaymentId,
                farmId = farmId,
                customerId = customerId,
                milkSaleId = saleId,
                paidOn = saleDate,
                amount = amount,
                method = "CASH",
                notes = "Auto cash payment for sale",
                serverVersion = 0,
                voided = false,
                deleted = false,
                syncState = LocalSyncState.SAVED_OFFLINE,
                updatedAtMillis = now,
                createdAtMillis = now,
            )
            // Payment is created server-side with the sale when cashPaymentId is set;
            // still store locally for offline ledger accuracy (no separate outbox).
        }

        dbManager.saveSaleAndOutboxes(farmId, sale, payment, outboxes)
        syncScheduler.enqueueImmediateSync()
        return sale
    }

    suspend fun voidOffline(farmId: String, saleId: String) {
        val existing = get(farmId, saleId) ?: return
        val now = System.currentTimeMillis()
        val voided = existing.copy(
            voided = true,
            deleted = true,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.MILK_SALE,
            entityId = saleId,
            op = "delete",
            payloadJson = null,
            expectedVersion = existing.serverVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveSaleAndOutboxes(farmId, voided, null, listOf(outbox))
        syncScheduler.enqueueImmediateSync()
    }
}
