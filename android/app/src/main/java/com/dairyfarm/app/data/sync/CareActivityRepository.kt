package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.entity.CareActivityEntity
import com.dairyfarm.app.data.local.entity.CareActivityLineEntity
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.CareActivityStock
import com.dairyfarm.app.domain.InventoryUnits
import com.dairyfarm.app.domain.Money
import com.dairyfarm.app.domain.StableIds
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

data class CareActivityLineInput(
    val cattleId: String,
    val itemId: String,
    val entryQty: String,
    val entryUnit: String,
    val dosageNote: String? = null,
    val sortOrder: Int = 0,
)

class InsufficientStockException : IllegalStateException("insufficient_stock")

@Singleton
class CareActivityRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val inventoryRepository: InventoryRepository,
    private val syncScheduler: SyncScheduler,
    moshi: Moshi,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    suspend fun observeActivities(
        farmId: String,
        cattleId: String = "",
        fromDate: String = "",
        toDate: String = "",
    ): Flow<List<CareActivityEntity>> =
        dbManager.dbForFarm(farmId).careActivityDao().observeFiltered(farmId, cattleId, fromDate, toDate)

    suspend fun observeRecent(farmId: String, limit: Int = 30): Flow<List<CareActivityEntity>> =
        dbManager.dbForFarm(farmId).careActivityDao().observeRecent(farmId, limit = limit)

    suspend fun listItemsForActivityType(farmId: String, activityType: String): List<InventoryItemEntity> {
        inventoryRepository.ensureDefaultCategories(farmId)
        val db = dbManager.dbForFarm(farmId)
        val slugs = if (activityType == "MEDICATION") {
            setOf("medication", "supplements")
        } else {
            setOf("feed")
        }
        val categoryIds = db.inventoryCategoryDao().listAll(farmId)
            .filter { it.slug in slugs }
            .map { it.id }
            .toSet()
        return db.inventoryItemDao().listAll(farmId)
            .filter { it.status == "ACTIVE" && it.categoryId in categoryIds }
    }

    suspend fun observeLines(farmId: String, activityId: String): Flow<List<CareActivityLineEntity>> =
        dbManager.dbForFarm(farmId).careActivityLineDao().observeForActivity(activityId)

    suspend fun getActivity(farmId: String, id: String): CareActivityEntity? =
        dbManager.dbForFarm(farmId).careActivityDao().get(id)

    suspend fun createFeed(
        activityId: String,
        farmId: String,
        businessDate: String,
        businessAtIso: String?,
        notes: String?,
        lines: List<CareActivityLineInput>,
        actorUserId: String?,
    ): CareActivityEntity = createActivity(
        activityId = activityId,
        farmId = farmId,
        activityType = "FEED",
        businessDate = businessDate,
        businessAtIso = businessAtIso,
        notes = notes,
        lines = lines,
        actorUserId = actorUserId,
    )

    suspend fun createMedication(
        activityId: String,
        farmId: String,
        businessDate: String,
        businessAtIso: String?,
        notes: String?,
        lines: List<CareActivityLineInput>,
        actorUserId: String?,
    ): CareActivityEntity = createActivity(
        activityId = activityId,
        farmId = farmId,
        activityType = "MEDICATION",
        businessDate = businessDate,
        businessAtIso = businessAtIso,
        notes = notes,
        lines = lines,
        actorUserId = actorUserId,
    )

    private suspend fun createActivity(
        activityId: String,
        farmId: String,
        activityType: String,
        businessDate: String,
        businessAtIso: String?,
        notes: String?,
        lines: List<CareActivityLineInput>,
        actorUserId: String?,
    ): CareActivityEntity {
        require(lines.isNotEmpty()) { "At least one line is required" }
        val now = System.currentTimeMillis()
        val outboxOpId = UUID.randomUUID().toString()

        val enriched = lines.mapIndexed { index, line ->
            val item = inventoryRepository.getItem(farmId, line.itemId)
                ?: throw IllegalArgumentException("Item not found")
            val factors = inventoryRepository.parseFactors(item.conversionFactorsJson)
            val entryQtyNorm = Money.volume3(Money.parseVolume(line.entryQty))
            val qtyBase = InventoryUnits.toBaseQuantity(
                entryQtyNorm,
                line.entryUnit,
                item.baseUnit,
                factors,
            )
            val lineId = UUID.randomUUID().toString()
            Triple(
                CareActivityLineEntity(
                    id = lineId,
                    farmId = farmId,
                    activityId = activityId,
                    cattleId = line.cattleId,
                    itemId = line.itemId,
                    entryQty = entryQtyNorm,
                    entryUnit = line.entryUnit.trim(),
                    qtyBase = qtyBase,
                    dosageNote = line.dosageNote?.trim()?.ifBlank { null },
                    sortOrder = if (line.sortOrder != 0) line.sortOrder else index,
                    voided = false,
                    deleted = false,
                ),
                qtyBase,
                lineId,
            )
        }

        val needByItem = CareActivityStock.aggregateNeedByItem(
            enriched.map { (lineEntity, qtyBase, _) ->
                CareActivityStock.LineNeed(lineEntity.itemId, qtyBase)
            },
        )
        val onHandByItem = needByItem.keys.associateWith { itemId ->
            inventoryRepository.onHandBase(farmId, itemId)
        }
        if (CareActivityStock.findInsufficientItem(needByItem, onHandByItem) != null) {
            throw InsufficientStockException()
        }

        val activity = CareActivityEntity(
            id = activityId,
            farmId = farmId,
            activityType = activityType,
            businessDate = businessDate,
            businessAtIso = businessAtIso?.trim()?.ifBlank { null },
            notes = notes?.trim()?.ifBlank { null },
            serverVersion = 0,
            syncState = LocalSyncState.SAVED_OFFLINE,
            voided = false,
            deleted = false,
            createdByUserId = actorUserId,
            createdAtMillis = now,
            updatedAtMillis = now,
        )

        val lineEntities = enriched.map { it.first }
        val movements = enriched.map { (lineEntity, qtyBase, lineId) ->
            val delta = InventoryUnits.signedBaseDelta("CONSUMPTION", qtyBase)
            InventoryMovementEntity(
                id = StableIds.careConsumptionMovementId(activityId, lineId),
                farmId = farmId,
                itemId = lineEntity.itemId,
                movementType = "CONSUMPTION",
                businessDate = businessDate,
                entryQty = lineEntity.entryQty,
                entryUnit = lineEntity.entryUnit,
                qtyDeltaBase = delta,
                activityId = activityId,
                activityLineId = lineId,
                operationId = StableIds.careConsumptionOperationId(outboxOpId, lineId),
                serverVersion = 0,
                voided = false,
                deleted = false,
                syncState = LocalSyncState.SAVED_OFFLINE,
                createdByUserId = actorUserId,
                updatedAtMillis = now,
                createdAtMillis = now,
            )
        }

        val payload = mapOf(
            "activityType" to activityType,
            "businessDate" to businessDate,
            "businessAt" to activity.businessAtIso,
            "notes" to activity.notes,
            "lines" to lineEntities.map { line ->
                mapOf(
                    "id" to line.id,
                    "cattleId" to line.cattleId,
                    "itemId" to line.itemId,
                    "entryQty" to line.entryQty,
                    "entryUnit" to line.entryUnit,
                    "dosageNote" to line.dosageNote,
                    "sortOrder" to line.sortOrder,
                )
            },
        )
        val outbox = SyncOutboxEntity(
            operationId = outboxOpId,
            farmId = farmId,
            entityType = SyncEntities.CARE_ACTIVITY,
            entityId = activityId,
            op = "upsert",
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = 0,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )

        dbManager.saveCareActivityCreate(farmId, activity, lineEntities, movements, outbox)
        syncScheduler.enqueueImmediateSync()
        return activity
    }

    suspend fun voidActivity(farmId: String, activityId: String) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.careActivityDao().get(activityId) ?: return
        if (existing.voided || existing.deleted) return
        val now = System.currentTimeMillis()
        val voidedActivity = existing.copy(
            voided = true,
            deleted = true,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
        )
        val lines = db.careActivityLineDao().listForActivity(activityId).map {
            it.copy(voided = true, deleted = true)
        }
        val movements = db.inventoryMovementDao().listForActivity(farmId, activityId).map {
            it.copy(voided = true, deleted = true, updatedAtMillis = now)
        }
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.CARE_ACTIVITY,
            entityId = activityId,
            op = "delete",
            payloadJson = null,
            expectedVersion = existing.serverVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveCareActivityVoid(farmId, voidedActivity, lines, movements, outbox)
        syncScheduler.enqueueImmediateSync()
    }

    suspend fun voidProvisionalConsumption(farmId: String, activityId: String) {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        val movements = db.inventoryMovementDao().listForActivity(farmId, activityId)
        for (mov in movements) {
            if (mov.movementType != "CONSUMPTION" || mov.voided || mov.deleted) continue
            db.inventoryMovementDao().upsert(
                mov.copy(voided = true, deleted = true, updatedAtMillis = now),
            )
        }
    }

}
