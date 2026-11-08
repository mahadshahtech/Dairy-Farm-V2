package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.Money
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class PaymentRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    private val customerRepository: CustomerRepository,
    moshi: Moshi,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    suspend fun observeForCustomer(farmId: String, customerId: String): Flow<List<CustomerPaymentEntity>> =
        dbManager.dbForFarm(farmId).customerPaymentDao().observeForCustomer(farmId, customerId)

    suspend fun get(farmId: String, paymentId: String): CustomerPaymentEntity? =
        dbManager.dbForFarm(farmId).customerPaymentDao().get(paymentId)

    suspend fun recordOffline(
        farmId: String,
        customerId: String,
        paidOn: String,
        amount: String,
        method: String,
        notes: String?,
        milkSaleId: String? = null,
        id: String? = null,
        expectedVersion: Long = 0,
    ): CustomerPaymentEntity {
        require(method == "CASH" || method == "BANK" || method == "OTHER") { "Invalid method" }
        require(Money.isPositive(amount)) { "Amount must be > 0" }

        val ledger = customerRepository.ledger(farmId, customerId)
        val existing = if (id != null) get(farmId, id) else null
        val ceiling = if (existing != null && !existing.voided) {
            Money.money2(Money.parse(ledger.outstanding).add(Money.parse(existing.amount)))
        } else {
            ledger.outstanding
        }
        if (Money.compare(amount, ceiling) > 0) {
            throw IllegalArgumentException("Payment exceeds outstanding $ceiling")
        }

        val now = System.currentTimeMillis()
        val paymentId = id ?: UUID.randomUUID().toString()
        val entity = CustomerPaymentEntity(
            id = paymentId,
            farmId = farmId,
            customerId = customerId,
            milkSaleId = milkSaleId,
            paidOn = paidOn,
            amount = Money.money2(Money.parse(amount)),
            method = method,
            notes = notes?.trim()?.ifBlank { null },
            serverVersion = existing?.serverVersion ?: 0,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        val payload = mapOf(
            "customerId" to customerId,
            "milkSaleId" to milkSaleId,
            "paidOn" to paidOn,
            "amount" to entity.amount,
            "method" to method,
            "notes" to entity.notes,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.CUSTOMER_PAYMENT,
            entityId = paymentId,
            op = "upsert",
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = if (existing == null) 0 else expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.savePaymentAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
        return entity
    }

    suspend fun voidOffline(farmId: String, paymentId: String) {
        val existing = get(farmId, paymentId) ?: return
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
            entityType = SyncEntities.CUSTOMER_PAYMENT,
            entityId = paymentId,
            op = "delete",
            payloadJson = null,
            expectedVersion = existing.serverVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.savePaymentAndOutbox(farmId, voided, outbox)
        syncScheduler.enqueueImmediateSync()
    }
}
