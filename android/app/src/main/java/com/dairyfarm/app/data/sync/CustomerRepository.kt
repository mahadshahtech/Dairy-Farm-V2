package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.Money
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

data class CustomerLedger(
    val totalLitres: String,
    val totalBilled: String,
    val totalPaid: String,
    val outstanding: String,
)

@Singleton
class CustomerRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    moshi: Moshi,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    suspend fun observeCustomers(
        farmId: String,
        status: String = "ACTIVE",
        query: String = "",
    ): Flow<List<CustomerEntity>> =
        dbManager.dbForFarm(farmId).customerDao()
            .observeFiltered(farmId, status, query.trim())

    suspend fun observeActive(farmId: String): Flow<List<CustomerEntity>> =
        dbManager.dbForFarm(farmId).customerDao().observeActive(farmId)

    suspend fun get(farmId: String, customerId: String): CustomerEntity? =
        dbManager.dbForFarm(farmId).customerDao().get(customerId)

    suspend fun ledger(farmId: String, customerId: String): CustomerLedger {
        val db = dbManager.dbForFarm(farmId)
        val sales = db.milkSaleDao().listForCustomer(farmId, customerId)
        val payments = db.customerPaymentDao().listForCustomer(farmId, customerId)
        val totalLitres = Money.sumVolumes(sales.map { it.litres })
        val totalBilled = Money.sum(sales.map { it.amount })
        val totalPaid = Money.sum(payments.map { it.amount })
        return CustomerLedger(
            totalLitres = totalLitres,
            totalBilled = totalBilled,
            totalPaid = totalPaid,
            outstanding = Money.subtract(totalBilled, totalPaid),
        )
    }

    suspend fun effectiveRate(farmId: String, customerId: String, farmDefault: String?): String? {
        val customer = get(farmId, customerId) ?: return farmDefault
        return customer.defaultMilkRate ?: farmDefault
    }

    suspend fun upsertOffline(
        farmId: String,
        id: String? = null,
        name: String,
        phone: String?,
        address: String?,
        notes: String?,
        status: String,
        defaultMilkRate: String?,
        expectedVersion: Long = 0,
    ): CustomerEntity {
        require(name.isNotBlank()) { "Customer name is required" }
        if (defaultMilkRate != null) {
            require(Money.isPositive(defaultMilkRate)) { "Rate must be > 0" }
        }
        val now = System.currentTimeMillis()
        val customerId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) get(farmId, id) else null
        val entity = CustomerEntity(
            id = customerId,
            farmId = farmId,
            name = name.trim(),
            phone = phone?.trim()?.ifBlank { null },
            address = address?.trim()?.ifBlank { null },
            notes = notes?.trim()?.ifBlank { null },
            status = status,
            defaultMilkRate = defaultMilkRate?.let { Money.money2(Money.parse(it)) },
            serverVersion = existing?.serverVersion ?: 0,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        val payload = mapOf(
            "name" to entity.name,
            "phone" to entity.phone,
            "address" to entity.address,
            "notes" to entity.notes,
            "status" to entity.status,
            "defaultMilkRate" to entity.defaultMilkRate,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.CUSTOMER,
            entityId = customerId,
            op = "upsert",
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = if (existing == null) 0 else expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveCustomerAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
        return entity
    }

    suspend fun deactivateOffline(farmId: String, customerId: String) {
        val existing = get(farmId, customerId) ?: return
        upsertOffline(
            farmId = farmId,
            id = customerId,
            name = existing.name,
            phone = existing.phone,
            address = existing.address,
            notes = existing.notes,
            status = "INACTIVE",
            defaultMilkRate = existing.defaultMilkRate,
            expectedVersion = existing.serverVersion,
        )
    }
}
