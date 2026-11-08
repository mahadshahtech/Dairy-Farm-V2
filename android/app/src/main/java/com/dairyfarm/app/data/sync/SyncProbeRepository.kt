package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.data.local.entity.SyncProbeEntity
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class SyncProbeRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    moshi: Moshi,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    suspend fun createOfflineProbe(farmId: String, title: String, body: String): SyncProbeEntity {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val operationId = UUID.randomUUID().toString()
        val probe = SyncProbeEntity(
            id = id,
            farmId = farmId,
            title = title,
            body = body,
            serverVersion = 0,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = now,
        )
        val outbox = SyncOutboxEntity(
            operationId = operationId,
            farmId = farmId,
            entityType = ENTITY_SYNC_PROBE,
            entityId = id,
            op = "upsert",
            payloadJson = mapAdapter.toJson(mapOf("title" to title, "body" to body)),
            expectedVersion = 0,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveProbeAndOutbox(farmId, probe, outbox)
        syncScheduler.enqueueImmediateSync()
        return probe
    }

    suspend fun observeProbes(farmId: String): Flow<List<SyncProbeEntity>> {
        val db = dbManager.dbForFarm(farmId)
        return db.syncProbeDao().observeActive(farmId)
    }

    suspend fun observePendingCount(farmId: String): Flow<Int> {
        val db = dbManager.dbForFarm(farmId)
        return db.syncOutboxDao().observePendingCount()
    }

    suspend fun observeNeedsAttention(farmId: String): Flow<List<SyncOutboxEntity>> {
        val db = dbManager.dbForFarm(farmId)
        return db.syncOutboxDao().observeNeedsAttention()
    }

    suspend fun observeNeedsAttentionCount(farmId: String): Flow<Int> {
        val db = dbManager.dbForFarm(farmId)
        return db.syncOutboxDao().observeNeedsAttentionCount()
    }

    suspend fun observeSyncState(farmId: String) =
        dbManager.dbForFarm(farmId).syncStateDao().observe(farmId)

    /**
     * Re-queue NEEDS_ATTENTION rows for push.
     *
     * `version_conflict` / `rejected` receipts are sticky on the server keyed by
     * [SyncOutboxEntity.operationId]. Blindly flipping status to PENDING re-hits the
     * cached conflict. For version conflicts with a known [SyncOutboxEntity.serverVersion],
     * supersede the old op (DONE) and enqueue a **new** operationId with
     * expectedVersion = serverVersion so optimistic concurrency can succeed without
     * discarding the local payload.
     */
    suspend fun retryNeedsAttention(farmId: String) {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        val attention = db.syncOutboxDao().listNeedsAttention()
        for (row in attention) {
            val serverVer = row.serverVersion
            if (
                (row.lastErrorCode == "version_conflict" || row.lastErrorCode == "conflict") &&
                serverVer != null &&
                serverVer >= 0
            ) {
                db.syncOutboxDao().update(
                    row.copy(
                        status = OutboxStatus.DONE,
                        lastErrorCode = "superseded_rebased",
                        lastErrorMessage = "Rebased onto serverVersion=$serverVer with new operationId",
                        updatedAtMillis = now,
                    ),
                )
                db.syncOutboxDao().insert(
                    row.copy(
                        operationId = UUID.randomUUID().toString(),
                        expectedVersion = serverVer,
                        status = OutboxStatus.PENDING,
                        attemptCount = 0,
                        lastErrorCode = null,
                        lastErrorMessage = null,
                        serverVersion = serverVer,
                        createdAtMillis = now,
                        updatedAtMillis = now,
                        nextAttemptAtMillis = 0,
                    ),
                )
                bumpLocalServerVersion(farmId, row.entityType, row.entityId, serverVer, now)
            } else {
                db.syncOutboxDao().update(
                    row.copy(
                        status = OutboxStatus.PENDING,
                        nextAttemptAtMillis = 0,
                        updatedAtMillis = now,
                        lastErrorCode = null,
                        lastErrorMessage = null,
                    ),
                )
            }
        }
        syncScheduler.enqueueImmediateSync()
    }

    private suspend fun bumpLocalServerVersion(
        farmId: String,
        entityType: String,
        entityId: String,
        serverVersion: Long,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        when (entityType) {
            SyncEntities.INVENTORY_ITEM -> db.inventoryItemDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.inventoryItemDao().upsert(
                        it.copy(serverVersion = serverVersion, updatedAtMillis = now),
                    )
                }
            }
            SyncEntities.INVENTORY_CATEGORY -> db.inventoryCategoryDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.inventoryCategoryDao().upsert(
                        it.copy(serverVersion = serverVersion, updatedAtMillis = now),
                    )
                }
            }
            SyncEntities.EXPENSE -> db.expenseDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.expenseDao().upsert(it.copy(serverVersion = serverVersion, updatedAtMillis = now))
                }
            }
            SyncEntities.EXPENSE_CATEGORY -> db.expenseCategoryDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.expenseCategoryDao().upsert(
                        it.copy(serverVersion = serverVersion, updatedAtMillis = now),
                    )
                }
            }
            SyncEntities.CUSTOMER -> db.customerDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.customerDao().upsert(it.copy(serverVersion = serverVersion, updatedAtMillis = now))
                }
            }
            SyncEntities.MILK_SALE -> db.milkSaleDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.milkSaleDao().upsert(it.copy(serverVersion = serverVersion, updatedAtMillis = now))
                }
            }
            SyncEntities.CUSTOMER_PAYMENT -> db.customerPaymentDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.customerPaymentDao().upsert(
                        it.copy(serverVersion = serverVersion, updatedAtMillis = now),
                    )
                }
            }
            SyncEntities.CATTLE -> db.cattleDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.cattleDao().upsert(it.copy(serverVersion = serverVersion, updatedAtMillis = now))
                }
            }
            SyncEntities.CARE_ACTIVITY -> db.careActivityDao().get(entityId)?.let {
                if (it.serverVersion < serverVersion) {
                    db.careActivityDao().upsert(
                        it.copy(serverVersion = serverVersion, updatedAtMillis = now),
                    )
                }
            }
            else -> Unit
        }
    }

    companion object {
        const val ENTITY_SYNC_PROBE = SyncEntities.SYNC_PROBE
    }
}
