package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.ReceiptUploadState
import com.dairyfarm.app.data.local.entity.CareActivityEntity
import com.dairyfarm.app.data.local.entity.CareActivityLineEntity
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.ExpenseCategoryEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
import com.dairyfarm.app.data.local.entity.InventoryCategoryEntity
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.data.local.entity.SyncProbeEntity
import com.dairyfarm.app.data.local.entity.SyncStateEntity
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.io.IOException
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

@Singleton
class SyncEngine @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncApi: SyncApi,
    private val authRepository: AuthRepository,
    private val expenseRepository: Provider<ExpenseRepository>,
    private val cattleRepository: Provider<CattleRepository>,
    moshi: Moshi,
) {
    private val mutex = Mutex()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )
    private val stringMapAdapter = moshi.adapter<Map<String, String>>(
        Types.newParameterizedType(Map::class.java, String::class.java, String::class.java),
    )

    suspend fun syncNow(): SyncRunResult = mutex.withLock {
        val session = authRepository.session.value
            ?: return SyncRunResult(success = false, message = "Not signed in")
        val farmId = session.farm.id
        val db = dbManager.dbForFarm(farmId)

        val meta = db.localSessionMetaDao().get()
        if (meta != null && meta.farmId != farmId) {
            return SyncRunResult(success = false, message = "Local farm mismatch — sign in again")
        }

        db.syncStateDao().upsert(
            (db.syncStateDao().get(farmId) ?: SyncStateEntity(farmId)).copy(isSyncing = true),
        )

        return try {
            pushOutbox(farmId)
            pullChanges(farmId)
            // Attachment binaries upload only after the parent row is on the server.
            expenseRepository.get().uploadPendingReceipts(farmId)
            cattleRepository.get().uploadPendingPhotos(farmId)
            cattleRepository.get().downloadMissingPhotos(farmId)
            val state = db.syncStateDao().get(farmId) ?: SyncStateEntity(farmId)
            db.syncStateDao().upsert(
                state.copy(
                    isSyncing = false,
                    lastSuccessfulSyncAtMillis = System.currentTimeMillis(),
                    lastErrorMessage = null,
                ),
            )
            SyncRunResult(success = true, message = "Synced")
        } catch (e: HttpException) {
            if (e.code() == 401) {
                val refreshed = authRepository.refreshSessionIfNeeded()
                if (refreshed) {
                    markNotSyncing(farmId, "Session refreshed — retry sync")
                    return SyncRunResult(success = false, message = "Session refreshed — retry", retry = true)
                }
                markNotSyncing(farmId, "Session expired")
                return SyncRunResult(success = false, message = "Session expired", authExpired = true)
            }
            markNotSyncing(farmId, e.message())
            SyncRunResult(success = false, message = "HTTP ${e.code()}")
        } catch (e: IOException) {
            markNotSyncing(farmId, "Offline")
            SyncRunResult(success = false, message = "Offline", retry = true)
        } catch (e: Exception) {
            markNotSyncing(farmId, e.message)
            SyncRunResult(success = false, message = e.message ?: "Sync failed")
        }
    }

    private suspend fun markNotSyncing(farmId: String, error: String?) {
        val db = dbManager.dbForFarm(farmId)
        val state = db.syncStateDao().get(farmId) ?: SyncStateEntity(farmId)
        db.syncStateDao().upsert(
            state.copy(isSyncing = false, lastErrorMessage = error),
        )
    }

    private suspend fun pushOutbox(farmId: String) {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        // Interrupted pushes (process kill / offline mid-flight) leave rows IN_FLIGHT forever
        // because dueOperations only selects PENDING / NEEDS_ATTENTION.
        db.syncOutboxDao().reclaimInFlight(now)
        val due = db.syncOutboxDao().dueOperations(now, limit = 50)
        if (due.isEmpty()) return

        val request = SyncPushRequest(
            operations = due.map { row ->
                val payload = row.payloadJson?.let { mapAdapter.fromJson(it) }
                SyncPushOperationDto(
                    operationId = row.operationId,
                    entityType = row.entityType,
                    op = row.op,
                    entityId = row.entityId,
                    expectedVersion = row.expectedVersion,
                    payload = payload,
                )
            },
        )

        due.forEach { row ->
            db.syncOutboxDao().update(
                row.copy(status = OutboxStatus.IN_FLIGHT, updatedAtMillis = now),
            )
        }

        val response = try {
            syncApi.push(request)
        } catch (e: Exception) {
            db.syncOutboxDao().reclaimInFlight(System.currentTimeMillis())
            throw e
        }
        val byId = response.results.associateBy { it.operationId }

        for (row in due) {
            val result = byId[row.operationId]
            if (result == null) {
                scheduleRetry(row, "missing_result", "Server omitted operation result")
                continue
            }
            when (result.status) {
                "applied", "duplicate" -> acknowledgeApplied(row, result)
                "conflict", "rejected" -> markNeedsAttention(row, result)
                else -> scheduleRetry(row, "unknown_status", result.status)
            }
        }
    }

    private suspend fun acknowledgeApplied(row: SyncOutboxEntity, result: SyncOpResultDto) {
        val db = dbManager.dbForFarm(row.farmId)
        val version = result.version ?: row.serverVersion ?: 0
        val deleted = result.deleted == true
        val now = System.currentTimeMillis()
        val record = result.record

        when (row.entityType) {
            SyncEntities.SYNC_PROBE -> {
                val existing = db.syncProbeDao().get(row.entityId)
                db.syncProbeDao().upsert(
                    SyncProbeEntity(
                        id = row.entityId,
                        farmId = row.farmId,
                        title = record?.string("title") ?: existing?.title.orEmpty(),
                        body = record?.string("body") ?: existing?.body.orEmpty(),
                        serverVersion = version,
                        deleted = deleted,
                        syncState = LocalSyncState.SYNCED,
                        updatedAtMillis = now,
                        createdAtMillis = existing?.createdAtMillis ?: now,
                    ),
                )
            }
            SyncEntities.CUSTOMER -> applyCustomerRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.MILK_SALE -> applyMilkSaleRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.CUSTOMER_PAYMENT -> applyPaymentRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.EXPENSE_CATEGORY -> applyCategoryRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.EXPENSE -> applyExpenseRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.CATTLE -> applyCattleRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.MILK_PRODUCTION -> applyProductionRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.FEED_TYPE -> applyFeedTypeRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.FEED_CONSUMPTION -> applyFeedConsumptionRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.HEALTH_EVENT -> applyHealthRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.BREEDING_EVENT -> applyBreedingRecord(row.farmId, row.entityId, record, version, deleted, now)
            SyncEntities.INVENTORY_CATEGORY -> applyInventoryCategoryRecord(
                row.farmId, row.entityId, record, version, deleted, now,
            )
            SyncEntities.INVENTORY_ITEM -> applyInventoryItemRecord(
                row.farmId, row.entityId, record, version, deleted, now,
            )
            SyncEntities.INVENTORY_MOVEMENT -> applyInventoryMovementRecord(
                row.farmId, row.entityId, record, version, deleted, now,
            )
            SyncEntities.CARE_ACTIVITY -> applyCareActivityRecord(
                row.farmId, row.entityId, record, version, deleted, now,
            )
        }

        db.syncOutboxDao().update(
            row.copy(
                status = OutboxStatus.DONE,
                attemptCount = row.attemptCount + 1,
                serverVersion = version,
                lastErrorCode = null,
                lastErrorMessage = null,
                updatedAtMillis = now,
            ),
        )
    }

    private suspend fun markNeedsAttention(row: SyncOutboxEntity, result: SyncOpResultDto) {
        val db = dbManager.dbForFarm(row.farmId)
        val now = System.currentTimeMillis()
        db.syncOutboxDao().update(
            row.copy(
                status = OutboxStatus.NEEDS_ATTENTION,
                attemptCount = row.attemptCount + 1,
                lastErrorCode = result.code,
                lastErrorMessage = result.message,
                serverVersion = result.serverVersion,
                serverRecordJson = result.serverRecord?.let { mapAdapter.toJson(it) },
                updatedAtMillis = now,
            ),
        )
        when (row.entityType) {
            SyncEntities.SYNC_PROBE -> db.syncProbeDao().get(row.entityId)?.let {
                db.syncProbeDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.CUSTOMER -> db.customerDao().get(row.entityId)?.let {
                db.customerDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.MILK_SALE -> db.milkSaleDao().get(row.entityId)?.let {
                db.milkSaleDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.CUSTOMER_PAYMENT -> db.customerPaymentDao().get(row.entityId)?.let {
                db.customerPaymentDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.EXPENSE_CATEGORY -> db.expenseCategoryDao().get(row.entityId)?.let {
                db.expenseCategoryDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.EXPENSE -> db.expenseDao().get(row.entityId)?.let {
                db.expenseDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.CATTLE -> db.cattleDao().get(row.entityId)?.let {
                db.cattleDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.MILK_PRODUCTION -> db.milkProductionDao().get(row.entityId)?.let {
                db.milkProductionDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.FEED_TYPE -> db.feedTypeDao().get(row.entityId)?.let {
                db.feedTypeDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.FEED_CONSUMPTION -> db.feedConsumptionDao().get(row.entityId)?.let {
                db.feedConsumptionDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.HEALTH_EVENT -> db.healthEventDao().get(row.entityId)?.let {
                db.healthEventDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.BREEDING_EVENT -> db.breedingEventDao().get(row.entityId)?.let {
                db.breedingEventDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.INVENTORY_CATEGORY -> db.inventoryCategoryDao().get(row.entityId)?.let {
                db.inventoryCategoryDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.INVENTORY_ITEM -> db.inventoryItemDao().get(row.entityId)?.let {
                db.inventoryItemDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.INVENTORY_MOVEMENT -> db.inventoryMovementDao().get(row.entityId)?.let {
                db.inventoryMovementDao().upsert(it.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
            }
            SyncEntities.CARE_ACTIVITY -> {
                db.careActivityDao().get(row.entityId)?.let { activity ->
                    db.careActivityDao().upsert(activity.copy(syncState = LocalSyncState.NEEDS_ATTENTION))
                }
                if (result.code == "insufficient_stock") {
                    val nowVoid = System.currentTimeMillis()
                    db.inventoryMovementDao().listForActivity(row.farmId, row.entityId).forEach { mov ->
                        if (mov.movementType == "CONSUMPTION" && !mov.voided) {
                            db.inventoryMovementDao().upsert(
                                mov.copy(voided = true, deleted = true, updatedAtMillis = nowVoid),
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun scheduleRetry(row: SyncOutboxEntity, code: String, message: String) {
        val db = dbManager.dbForFarm(row.farmId)
        val attempts = row.attemptCount + 1
        val delay = min(60_000L * (2.0.pow(attempts.coerceAtMost(6))).toLong(), 3_600_000L)
        val now = System.currentTimeMillis()
        db.syncOutboxDao().update(
            row.copy(
                status = OutboxStatus.PENDING,
                attemptCount = attempts,
                lastErrorCode = code,
                lastErrorMessage = message,
                nextAttemptAtMillis = now + delay,
                updatedAtMillis = now,
            ),
        )
    }

    private suspend fun pullChanges(farmId: String) {
        val db = dbManager.dbForFarm(farmId)
        var cursor = db.syncStateDao().get(farmId)?.pullCursor ?: 0L
        var guard = 0
        while (guard < 20) {
            guard += 1
            val page = syncApi.pull(cursor = cursor, limit = 100)
            for (change in page.changes) {
                applyPulledChange(farmId, change)
            }
            cursor = page.nextCursor
            db.syncStateDao().upsert(
                (db.syncStateDao().get(farmId) ?: SyncStateEntity(farmId)).copy(pullCursor = cursor),
            )
            if (!page.hasMore || page.changes.isEmpty()) break
        }
    }

    private suspend fun applyPulledChange(farmId: String, change: SyncChangeDto) {
        val deleted = change.operation == "delete" || change.payload?.get("deletedAt") != null ||
            change.payload?.get("voidedAt") != null
        val now = System.currentTimeMillis()
        when (change.entityType) {
            SyncEntities.SYNC_PROBE -> {
                val db = dbManager.dbForFarm(farmId)
                val existing = db.syncProbeDao().get(change.entityId)
                db.syncProbeDao().upsert(
                    SyncProbeEntity(
                        id = change.entityId,
                        farmId = farmId,
                        title = change.payload?.string("title") ?: existing?.title.orEmpty(),
                        body = change.payload?.string("body") ?: existing?.body.orEmpty(),
                        serverVersion = change.version,
                        deleted = deleted,
                        syncState = LocalSyncState.SYNCED,
                        updatedAtMillis = now,
                        createdAtMillis = existing?.createdAtMillis ?: now,
                    ),
                )
            }
            SyncEntities.CUSTOMER -> applyCustomerRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.MILK_SALE -> applyMilkSaleRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.CUSTOMER_PAYMENT -> applyPaymentRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.EXPENSE_CATEGORY -> applyCategoryRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.EXPENSE -> applyExpenseRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.CATTLE -> applyCattleRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.MILK_PRODUCTION -> applyProductionRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.FEED_TYPE -> applyFeedTypeRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.FEED_CONSUMPTION -> applyFeedConsumptionRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.HEALTH_EVENT -> applyHealthRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.BREEDING_EVENT -> applyBreedingRecord(farmId, change.entityId, change.payload, change.version, deleted, now)
            SyncEntities.INVENTORY_CATEGORY -> applyInventoryCategoryRecord(
                farmId, change.entityId, change.payload, change.version, deleted, now,
            )
            SyncEntities.INVENTORY_ITEM -> applyInventoryItemRecord(
                farmId, change.entityId, change.payload, change.version, deleted, now,
            )
            SyncEntities.INVENTORY_MOVEMENT -> applyInventoryMovementRecord(
                farmId, change.entityId, change.payload, change.version, deleted, now,
            )
            SyncEntities.CARE_ACTIVITY -> applyCareActivityRecord(
                farmId, change.entityId, change.payload, change.version, deleted, now,
            )
        }
    }

    private suspend fun applyCustomerRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.customerDao().get(entityId)
        db.customerDao().upsert(
            CustomerEntity(
                id = entityId,
                farmId = farmId,
                name = record?.string("name") ?: existing?.name.orEmpty(),
                phone = record?.string("phone") ?: existing?.phone,
                address = record?.string("address") ?: existing?.address,
                notes = record?.string("notes") ?: existing?.notes,
                status = record?.string("status") ?: existing?.status ?: "ACTIVE",
                defaultMilkRate = record?.string("defaultMilkRate") ?: existing?.defaultMilkRate,
                serverVersion = version,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyMilkSaleRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.milkSaleDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        db.milkSaleDao().upsert(
            MilkSaleEntity(
                id = entityId,
                farmId = farmId,
                customerId = record?.string("customerId") ?: existing?.customerId.orEmpty(),
                saleDate = record?.string("saleDate") ?: existing?.saleDate.orEmpty(),
                litres = record?.string("litres") ?: existing?.litres ?: "0.000",
                rate = record?.string("rate") ?: existing?.rate ?: "0.00",
                amount = record?.string("amount") ?: existing?.amount ?: "0.00",
                saleType = record?.string("saleType") ?: existing?.saleType ?: "CREDIT",
                notes = record?.string("notes") ?: existing?.notes,
                linkedPaymentId = existing?.linkedPaymentId,
                serverVersion = version,
                voided = voided,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyPaymentRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.customerPaymentDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        db.customerPaymentDao().upsert(
            CustomerPaymentEntity(
                id = entityId,
                farmId = farmId,
                customerId = record?.string("customerId") ?: existing?.customerId.orEmpty(),
                milkSaleId = record?.string("milkSaleId") ?: existing?.milkSaleId,
                paidOn = record?.string("paidOn") ?: existing?.paidOn.orEmpty(),
                amount = record?.string("amount") ?: existing?.amount ?: "0.00",
                method = record?.string("method") ?: existing?.method ?: "CASH",
                notes = record?.string("notes") ?: existing?.notes,
                serverVersion = version,
                voided = voided,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyCategoryRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.expenseCategoryDao().get(entityId)
        db.expenseCategoryDao().upsert(
            ExpenseCategoryEntity(
                id = entityId,
                farmId = farmId,
                name = record?.string("name") ?: existing?.name.orEmpty(),
                sortOrder = (record?.get("sortOrder") as? Number)?.toInt()
                    ?: existing?.sortOrder ?: 0,
                isSystemDefault = record?.get("isSystemDefault") as? Boolean
                    ?: existing?.isSystemDefault ?: false,
                status = record?.string("status") ?: existing?.status ?: "ACTIVE",
                serverVersion = version,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyExpenseRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.expenseDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        val remoteKey = record?.string("receiptObjectKey")
        val receiptState = when {
            remoteKey != null -> ReceiptUploadState.UPLOADED
            existing?.receiptUploadState == ReceiptUploadState.PENDING ||
                existing?.receiptUploadState == ReceiptUploadState.FAILED ||
                existing?.receiptUploadState == ReceiptUploadState.UPLOADING ->
                existing.receiptUploadState
            existing?.receiptLocalPath != null -> ReceiptUploadState.PENDING
            else -> ReceiptUploadState.NONE
        }
        db.expenseDao().upsert(
            ExpenseEntity(
                id = entityId,
                farmId = farmId,
                categoryId = record?.string("categoryId") ?: existing?.categoryId.orEmpty(),
                expenseDate = record?.string("expenseDate") ?: existing?.expenseDate.orEmpty(),
                description = record?.string("description") ?: existing?.description.orEmpty(),
                quantity = record?.string("quantity") ?: existing?.quantity ?: "0.000",
                unit = record?.string("unit") ?: existing?.unit ?: "unit",
                rate = record?.string("rate") ?: existing?.rate ?: "0.00",
                amount = record?.string("amount") ?: existing?.amount ?: "0.00",
                notes = record?.string("notes") ?: existing?.notes,
                receiptLocalPath = existing?.receiptLocalPath,
                receiptRemoteKey = remoteKey ?: existing?.receiptRemoteKey,
                receiptContentType = record?.string("receiptContentType")
                    ?: existing?.receiptContentType,
                receiptUploadState = receiptState,
                serverVersion = version,
                voided = voided,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                createdByUserId = record?.string("createdBy") ?: existing?.createdByUserId,
                updatedByUserId = record?.string("updatedBy") ?: existing?.updatedByUserId,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyCattleRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.cattleDao().get(entityId)
        val remoteKey = record?.string("photoObjectKey")
        val photoState = when {
            remoteKey != null -> ReceiptUploadState.UPLOADED
            existing?.photoUploadState == ReceiptUploadState.PENDING ||
                existing?.photoUploadState == ReceiptUploadState.FAILED ->
                existing.photoUploadState
            existing?.photoLocalPath != null -> ReceiptUploadState.PENDING
            else -> ReceiptUploadState.NONE
        }
        db.cattleDao().upsert(
            com.dairyfarm.app.data.local.entity.CattleEntity(
                id = entityId,
                farmId = farmId,
                tag = record?.string("tag") ?: existing?.tag.orEmpty(),
                name = record?.string("name") ?: existing?.name,
                animalType = record?.string("animalType") ?: existing?.animalType ?: "COW",
                breed = record?.string("breed") ?: existing?.breed,
                dateOfBirth = record?.string("dateOfBirth") ?: existing?.dateOfBirth,
                estimatedAgeYears = record?.string("estimatedAgeYears") ?: existing?.estimatedAgeYears,
                acquisitionDate = record?.string("acquisitionDate") ?: existing?.acquisitionDate,
                acquisitionCost = record?.string("acquisitionCost") ?: existing?.acquisitionCost,
                gender = record?.string("gender") ?: existing?.gender ?: "FEMALE",
                lactationStatus = record?.string("lactationStatus") ?: existing?.lactationStatus,
                productionStatus = record?.string("productionStatus") ?: existing?.productionStatus,
                weightKg = record?.string("weightKg") ?: existing?.weightKg,
                notes = record?.string("notes") ?: existing?.notes,
                identificationDetails = record?.string("identificationDetails")
                    ?: existing?.identificationDetails,
                status = record?.string("status") ?: existing?.status ?: "ACTIVE",
                photoLocalPath = existing?.photoLocalPath,
                photoRemoteKey = remoteKey ?: existing?.photoRemoteKey,
                photoContentType = record?.string("photoContentType") ?: existing?.photoContentType,
                photoUploadState = photoState,
                serverVersion = version,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyProductionRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.milkProductionDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        db.milkProductionDao().upsert(
            com.dairyfarm.app.data.local.entity.MilkProductionEntity(
                id = entityId,
                farmId = farmId,
                cattleId = record?.string("cattleId") ?: existing?.cattleId.orEmpty(),
                productionDate = record?.string("productionDate")
                    ?: existing?.productionDate.orEmpty(),
                session = record?.string("session") ?: existing?.session.orEmpty(),
                litres = record?.string("litres") ?: existing?.litres ?: "0.000",
                notes = record?.string("notes") ?: existing?.notes,
                serverVersion = version,
                voided = voided,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                createdByUserId = record?.string("createdBy") ?: existing?.createdByUserId,
                updatedByUserId = record?.string("updatedBy") ?: existing?.updatedByUserId,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyFeedTypeRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.feedTypeDao().get(entityId)
        db.feedTypeDao().upsert(
            com.dairyfarm.app.data.local.entity.FeedTypeEntity(
                id = entityId,
                farmId = farmId,
                name = record?.string("name") ?: existing?.name.orEmpty(),
                category = record?.string("category") ?: existing?.category ?: "GENERAL",
                unit = record?.string("unit") ?: existing?.unit ?: "kg",
                unitCost = record?.string("unitCost") ?: existing?.unitCost,
                notes = record?.string("notes") ?: existing?.notes,
                status = record?.string("status") ?: existing?.status ?: "ACTIVE",
                serverVersion = version,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyFeedConsumptionRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.feedConsumptionDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        db.feedConsumptionDao().upsert(
            com.dairyfarm.app.data.local.entity.FeedConsumptionEntity(
                id = entityId,
                farmId = farmId,
                feedTypeId = record?.string("feedTypeId") ?: existing?.feedTypeId.orEmpty(),
                cattleId = record?.string("cattleId") ?: existing?.cattleId,
                groupLabel = record?.string("groupLabel") ?: existing?.groupLabel,
                consumedOn = record?.string("consumedOn") ?: existing?.consumedOn.orEmpty(),
                quantity = record?.string("quantity") ?: existing?.quantity ?: "0.000",
                estimatedCost = record?.string("estimatedCost") ?: existing?.estimatedCost,
                notes = record?.string("notes") ?: existing?.notes,
                serverVersion = version,
                voided = voided,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyHealthRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.healthEventDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        db.healthEventDao().upsert(
            com.dairyfarm.app.data.local.entity.HealthEventEntity(
                id = entityId,
                farmId = farmId,
                cattleId = record?.string("cattleId") ?: existing?.cattleId.orEmpty(),
                eventType = record?.string("eventType") ?: existing?.eventType.orEmpty(),
                eventDate = record?.string("eventDate") ?: existing?.eventDate.orEmpty(),
                title = record?.string("title") ?: existing?.title.orEmpty(),
                diagnosis = record?.string("diagnosis") ?: existing?.diagnosis,
                medication = record?.string("medication") ?: existing?.medication,
                dosage = record?.string("dosage") ?: existing?.dosage,
                veterinarian = record?.string("veterinarian") ?: existing?.veterinarian,
                notes = record?.string("notes") ?: existing?.notes,
                treatmentCost = record?.string("treatmentCost") ?: existing?.treatmentCost,
                linkedExpenseId = record?.string("linkedExpenseId") ?: existing?.linkedExpenseId,
                followUpDate = record?.string("followUpDate") ?: existing?.followUpDate,
                nextDueDate = record?.string("nextDueDate") ?: existing?.nextDueDate,
                serverVersion = version,
                voided = voided,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyBreedingRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.breedingEventDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        db.breedingEventDao().upsert(
            com.dairyfarm.app.data.local.entity.BreedingEventEntity(
                id = entityId,
                farmId = farmId,
                cattleId = record?.string("cattleId") ?: existing?.cattleId.orEmpty(),
                eventType = record?.string("eventType") ?: existing?.eventType.orEmpty(),
                eventDate = record?.string("eventDate") ?: existing?.eventDate.orEmpty(),
                method = record?.string("method") ?: existing?.method,
                sireOrSemenId = record?.string("sireOrSemenId") ?: existing?.sireOrSemenId,
                result = record?.string("result") ?: existing?.result,
                expectedCalvingDate = record?.string("expectedCalvingDate")
                    ?: existing?.expectedCalvingDate,
                pregnancyCheckDueDate = record?.string("pregnancyCheckDueDate")
                    ?: existing?.pregnancyCheckDueDate,
                calfTag = record?.string("calfTag") ?: existing?.calfTag,
                calfGender = record?.string("calfGender") ?: existing?.calfGender,
                notes = record?.string("notes") ?: existing?.notes,
                serverVersion = version,
                voided = voided,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyInventoryCategoryRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.inventoryCategoryDao().get(entityId)
        db.inventoryCategoryDao().upsert(
            InventoryCategoryEntity(
                id = entityId,
                farmId = farmId,
                name = record?.string("name") ?: existing?.name.orEmpty(),
                slug = record?.string("slug") ?: existing?.slug,
                sortOrder = (record?.get("sortOrder") as? Number)?.toInt()
                    ?: existing?.sortOrder ?: 0,
                isSystemDefault = record?.get("isSystemDefault") as? Boolean
                    ?: existing?.isSystemDefault ?: false,
                status = record?.string("status") ?: existing?.status ?: "ACTIVE",
                serverVersion = version,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyInventoryItemRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.inventoryItemDao().get(entityId)
        db.inventoryItemDao().upsert(
            InventoryItemEntity(
                id = entityId,
                farmId = farmId,
                categoryId = record?.string("categoryId") ?: existing?.categoryId.orEmpty(),
                name = record?.string("name") ?: existing?.name.orEmpty(),
                baseUnit = record?.string("baseUnit") ?: existing?.baseUnit ?: "kg",
                conversionFactorsJson = conversionFactorsJson(record, existing?.conversionFactorsJson),
                reorderLevel = record?.string("reorderLevel") ?: existing?.reorderLevel ?: "0.000",
                notes = record?.string("notes") ?: existing?.notes,
                status = record?.string("status") ?: existing?.status ?: "ACTIVE",
                serverVersion = version,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                createdByUserId = record?.string("createdBy") ?: existing?.createdByUserId,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyInventoryMovementRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.inventoryMovementDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        db.inventoryMovementDao().upsert(
            InventoryMovementEntity(
                id = entityId,
                farmId = farmId,
                itemId = record?.string("itemId") ?: existing?.itemId.orEmpty(),
                movementType = record?.string("movementType") ?: existing?.movementType.orEmpty(),
                businessDate = record?.string("businessDate") ?: existing?.businessDate.orEmpty(),
                entryQty = record?.string("entryQty") ?: existing?.entryQty ?: "0.000",
                entryUnit = record?.string("entryUnit") ?: existing?.entryUnit ?: "kg",
                qtyDeltaBase = record?.string("qtyDeltaBase") ?: existing?.qtyDeltaBase ?: "0.000000",
                unitCost = record?.string("unitCost") ?: existing?.unitCost,
                lineCost = record?.string("lineCost") ?: existing?.lineCost,
                supplier = record?.string("supplier") ?: existing?.supplier,
                notes = record?.string("notes") ?: existing?.notes,
                linkedExpenseId = record?.string("linkedExpenseId") ?: existing?.linkedExpenseId,
                activityId = record?.string("activityId") ?: existing?.activityId,
                activityLineId = record?.string("activityLineId") ?: existing?.activityLineId,
                operationId = record?.string("operationId") ?: existing?.operationId.orEmpty(),
                serverVersion = version,
                voided = voided,
                deleted = deleted,
                syncState = LocalSyncState.SYNCED,
                createdByUserId = record?.string("createdBy") ?: existing?.createdByUserId,
                updatedAtMillis = now,
                createdAtMillis = existing?.createdAtMillis ?: now,
            ),
        )
    }

    private suspend fun applyCareActivityRecord(
        farmId: String,
        entityId: String,
        record: Map<String, Any?>?,
        version: Long,
        deleted: Boolean,
        now: Long,
    ) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.careActivityDao().get(entityId)
        val voided = deleted || record?.get("voidedAt") != null
        db.careActivityDao().upsert(
            CareActivityEntity(
                id = entityId,
                farmId = farmId,
                activityType = record?.string("activityType") ?: existing?.activityType.orEmpty(),
                businessDate = record?.string("businessDate") ?: existing?.businessDate.orEmpty(),
                businessAtIso = record?.string("businessAt") ?: existing?.businessAtIso,
                notes = record?.string("notes") ?: existing?.notes,
                serverVersion = version,
                syncState = LocalSyncState.SYNCED,
                voided = voided,
                deleted = deleted,
                createdByUserId = record?.string("createdBy") ?: existing?.createdByUserId,
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now,
            ),
        )
        @Suppress("UNCHECKED_CAST")
        val rawLines = record?.get("lines") as? List<Map<String, Any?>>
        if (rawLines != null) {
            db.careActivityLineDao().deleteForActivity(farmId, entityId)
            val lineEntities = rawLines.mapNotNull { line ->
                val lineId = line.string("id") ?: return@mapNotNull null
                val lineDeleted = line.get("deletedAt") != null
                val lineVoided = lineDeleted || line.get("voidedAt") != null
                CareActivityLineEntity(
                    id = lineId,
                    farmId = farmId,
                    activityId = entityId,
                    cattleId = line.string("cattleId").orEmpty(),
                    itemId = line.string("itemId").orEmpty(),
                    entryQty = line.string("entryQty") ?: "0.000",
                    entryUnit = line.string("entryUnit") ?: "kg",
                    qtyBase = line.string("qtyBase") ?: "0.000000",
                    dosageNote = line.string("dosageNote"),
                    sortOrder = (line["sortOrder"] as? Number)?.toInt() ?: 0,
                    voided = lineVoided,
                    deleted = lineDeleted,
                )
            }
            if (lineEntities.isNotEmpty()) {
                db.careActivityLineDao().upsertAll(lineEntities)
            }
        }
    }

    private fun conversionFactorsJson(record: Map<String, Any?>?, fallback: String?): String {
        @Suppress("UNCHECKED_CAST")
        val raw = record?.get("conversionFactors") as? Map<String, Any?> ?: return fallback ?: "{}"
        val normalized = raw.mapValues { (_, v) -> v?.toString() ?: "" }
        return stringMapAdapter.toJson(normalized)
    }
}

private fun Map<String, Any?>.string(key: String): String? {
    val v = this[key] ?: return null
    return when (v) {
        is String -> v
        is Number -> v.toString()
        else -> v.toString()
    }
}

data class SyncRunResult(
    val success: Boolean,
    val message: String,
    val retry: Boolean = false,
    val authExpired: Boolean = false,
)
