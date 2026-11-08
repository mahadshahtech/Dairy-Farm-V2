package com.dairyfarm.app.data.sync

import androidx.room.withTransaction
import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.entity.InventoryCategoryEntity
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.InventoryOnHand
import com.dairyfarm.app.domain.InventoryUnits
import com.dairyfarm.app.domain.Money
import com.dairyfarm.app.domain.StableIds
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import retrofit2.http.GET
import retrofit2.http.Query

data class ItemOnHandRow(
    val item: InventoryItemEntity,
    val onHand: String,
    val lowStock: Boolean,
)

interface InventoryApi {
    @GET("v1/inventory/categories")
    suspend fun listCategories(
        @Query("includeInactive") includeInactive: Boolean = true,
    ): Map<String, Any?>
}

@Singleton
class InventoryRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    private val inventoryApi: InventoryApi,
    moshi: Moshi,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )
    private val factorsAdapter = moshi.adapter<Map<String, String>>(
        Types.newParameterizedType(Map::class.java, String::class.java, String::class.java),
    )

    suspend fun observeCategories(farmId: String, includeInactive: Boolean = false): Flow<List<InventoryCategoryEntity>> =
        dbManager.dbForFarm(farmId).inventoryCategoryDao().observe(farmId, includeInactive)

    suspend fun observeItems(
        farmId: String,
        categoryId: String = "",
        includeInactive: Boolean = false,
    ): Flow<List<InventoryItemEntity>> =
        dbManager.dbForFarm(farmId).inventoryItemDao().observeFiltered(farmId, categoryId, includeInactive)

    suspend fun observeItemsWithOnHand(
        farmId: String,
        categoryId: String = "",
        includeInactive: Boolean = false,
    ): Flow<List<ItemOnHandRow>> {
        val db = dbManager.dbForFarm(farmId)
        return combine(
            db.inventoryItemDao().observeFiltered(farmId, categoryId, includeInactive),
            db.inventoryMovementDao().observeActive(farmId),
        ) { items, movements ->
            val grouped = movements.groupBy { it.itemId }
            items.map { item ->
                val onHand = InventoryOnHand.sumMovements(grouped[item.id].orEmpty())
                ItemOnHandRow(
                    item = item,
                    onHand = onHand,
                    lowStock = InventoryOnHand.isLowStock(onHand, item.reorderLevel),
                )
            }
        }
    }

    suspend fun observeMovements(farmId: String, itemId: String): Flow<List<InventoryMovementEntity>> =
        dbManager.dbForFarm(farmId).inventoryMovementDao().observeForItem(farmId, itemId)

    suspend fun getItem(farmId: String, id: String): InventoryItemEntity? =
        dbManager.dbForFarm(farmId).inventoryItemDao().get(id)

    suspend fun getCategory(farmId: String, id: String): InventoryCategoryEntity? =
        dbManager.dbForFarm(farmId).inventoryCategoryDao().get(id)

    suspend fun getMovement(farmId: String, id: String): InventoryMovementEntity? =
        dbManager.dbForFarm(farmId).inventoryMovementDao().get(id)

    suspend fun ensureDefaultCategories(farmId: String) {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        InventoryDefaults.CATEGORIES.forEachIndexed { index, def ->
            val id = StableIds.inventoryCategoryId(farmId, def.slug)
            if (db.inventoryCategoryDao().get(id) != null) return@forEachIndexed
            db.inventoryCategoryDao().upsert(
                InventoryCategoryEntity(
                    id = id,
                    farmId = farmId,
                    name = def.name,
                    slug = def.slug,
                    sortOrder = index,
                    isSystemDefault = true,
                    status = "ACTIVE",
                    serverVersion = 0,
                    deleted = false,
                    syncState = LocalSyncState.SAVED_OFFLINE,
                    updatedAtMillis = now,
                    createdAtMillis = now,
                ),
            )
        }
    }

    suspend fun syncRemoteCategories(farmId: String) {
        try {
            val raw = inventoryApi.listCategories(includeInactive = true)
            @Suppress("UNCHECKED_CAST")
            val rows = raw["categories"] as? List<Map<String, Any?>> ?: return
            applyRemoteCategories(farmId, rows)
        } catch (_: Exception) {
            // offline
        }
    }

    private suspend fun applyRemoteCategories(farmId: String, remote: List<Map<String, Any?>>) {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        for (raw in remote) {
            val id = raw["id"] as? String ?: continue
            val name = raw["name"] as? String ?: continue
            db.inventoryCategoryDao().upsert(
                InventoryCategoryEntity(
                    id = id,
                    farmId = farmId,
                    name = name,
                    slug = raw["slug"] as? String,
                    sortOrder = (raw["sortOrder"] as? Number)?.toInt() ?: 0,
                    isSystemDefault = raw["isSystemDefault"] as? Boolean ?: false,
                    status = raw["status"] as? String ?: "ACTIVE",
                    serverVersion = (raw["version"] as? Number)?.toLong() ?: 1,
                    deleted = raw["deletedAt"] != null,
                    syncState = LocalSyncState.SYNCED,
                    updatedAtMillis = now,
                    createdAtMillis = now,
                ),
            )
        }
    }

    suspend fun onHandBase(farmId: String, itemId: String, excludeMovementId: String = ""): String {
        val rows = dbManager.dbForFarm(farmId).inventoryMovementDao()
            .listForOnHand(farmId, itemId, excludeMovementId)
        return InventoryOnHand.sumMovements(rows)
    }

    suspend fun upsertCategory(
        farmId: String,
        id: String? = null,
        name: String,
        slug: String? = null,
        sortOrder: Int = 0,
        status: String = "ACTIVE",
        isSystemDefault: Boolean = false,
        expectedVersion: Long = 0,
    ): InventoryCategoryEntity {
        require(name.isNotBlank()) { "Category name is required" }
        val now = System.currentTimeMillis()
        val categoryId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) getCategory(farmId, id) else null
        val entity = InventoryCategoryEntity(
            id = categoryId,
            farmId = farmId,
            name = name.trim(),
            slug = slug?.trim()?.ifBlank { null } ?: existing?.slug,
            sortOrder = sortOrder,
            isSystemDefault = existing?.isSystemDefault ?: isSystemDefault,
            status = status,
            serverVersion = existing?.serverVersion ?: 0,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        val payload = mapOf(
            "name" to entity.name,
            "slug" to entity.slug,
            "sortOrder" to entity.sortOrder,
            "status" to entity.status,
            "isSystemDefault" to entity.isSystemDefault,
        )
        enqueueCategory(
            farmId,
            entity,
            payload,
            resolveExpectedVersion(existing?.serverVersion, existing == null, expectedVersion),
        )
        return entity
    }

    suspend fun saveItem(
        farmId: String,
        userId: String?,
        id: String? = null,
        categoryId: String,
        name: String,
        baseUnit: String,
        conversionFactors: Map<String, String> = emptyMap(),
        reorderLevel: String = "0",
        notes: String? = null,
        status: String = "ACTIVE",
        expectedVersion: Long = 0,
    ): InventoryItemEntity {
        require(name.isNotBlank()) { "Item name is required" }
        require(InventoryUnits.isSupported(baseUnit)) { "Unsupported base unit" }
        val now = System.currentTimeMillis()
        val itemId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) getItem(farmId, id) else null
        val factorsJson = factorsAdapter.toJson(conversionFactors)
        val entity = InventoryItemEntity(
            id = itemId,
            farmId = farmId,
            categoryId = categoryId,
            name = name.trim(),
            baseUnit = baseUnit.trim(),
            conversionFactorsJson = factorsJson,
            reorderLevel = Money.volume3(Money.parseVolume(reorderLevel.ifBlank { "0" })),
            notes = notes?.trim()?.ifBlank { null },
            status = status,
            serverVersion = existing?.serverVersion ?: 0,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            createdByUserId = existing?.createdByUserId ?: userId,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        val payload = mapOf(
            "categoryId" to categoryId,
            "name" to entity.name,
            "baseUnit" to entity.baseUnit,
            "conversionFactors" to conversionFactors,
            "reorderLevel" to entity.reorderLevel,
            "notes" to entity.notes,
            "status" to entity.status,
        )
        enqueueItem(
            farmId,
            entity,
            payload,
            resolveExpectedVersion(existing?.serverVersion, existing == null, expectedVersion),
        )
        return entity
    }

    /**
     * Updates must send the local serverVersion (optimistic concurrency). Callers that omit
     * [expectedVersion] (default 0) previously caused sticky `version_conflict` on every edit.
     */
    private fun resolveExpectedVersion(
        localServerVersion: Long?,
        isCreate: Boolean,
        expectedVersion: Long,
    ): Long {
        if (isCreate) return 0L
        if (expectedVersion > 0L) return expectedVersion
        return localServerVersion ?: 0L
    }

    suspend fun recordMovement(
        farmId: String,
        userId: String?,
        itemId: String,
        movementType: String,
        businessDate: String,
        entryQty: String,
        entryUnit: String,
        unitCost: String? = null,
        supplier: String? = null,
        notes: String? = null,
        linkedExpenseId: String? = null,
        sign: String? = null,
    ): InventoryMovementEntity {
        val item = getItem(farmId, itemId) ?: throw IllegalArgumentException("Item not found")
        val factors = parseFactors(item.conversionFactorsJson)
        val baseQty = InventoryUnits.toBaseQuantity(entryQty, entryUnit, item.baseUnit, factors)
        val delta = InventoryUnits.signedBaseDelta(movementType, baseQty, sign = sign)
        if (InventoryOnHand.rejectsOutboundLocally(movementType, delta)) {
            val onHand = onHandBase(farmId, itemId)
            if (InventoryOnHand.wouldGoNegative(onHand, delta)) {
                throw IllegalStateException("insufficient_stock")
            }
        }
        val entryQtyNorm = Money.volume3(Money.parseVolume(entryQty))
        var lineCost: String? = null
        val unitCostNorm = unitCost?.takeIf { it.isNotBlank() }?.let { Money.money2(Money.parse(it)) }
        if (unitCostNorm != null) {
            lineCost = Money.computeSaleAmount(entryQtyNorm, unitCostNorm)
        }
        val now = System.currentTimeMillis()
        val movementId = UUID.randomUUID().toString()
        val operationId = UUID.randomUUID().toString()
        val entity = InventoryMovementEntity(
            id = movementId,
            farmId = farmId,
            itemId = itemId,
            movementType = movementType,
            businessDate = businessDate,
            entryQty = entryQtyNorm,
            entryUnit = entryUnit.trim(),
            qtyDeltaBase = delta,
            unitCost = unitCostNorm,
            lineCost = lineCost,
            supplier = supplier?.trim()?.ifBlank { null },
            notes = notes?.trim()?.ifBlank { null },
            linkedExpenseId = linkedExpenseId?.trim()?.ifBlank { null },
            operationId = operationId,
            serverVersion = 0,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            createdByUserId = userId,
            updatedAtMillis = now,
            createdAtMillis = now,
        )
        val payload = mutableMapOf<String, Any?>(
            "itemId" to itemId,
            "movementType" to movementType,
            "businessDate" to businessDate,
            "entryQty" to entity.entryQty,
            "entryUnit" to entity.entryUnit,
            "notes" to entity.notes,
        )
        if (unitCostNorm != null) payload["unitCost"] = unitCostNorm
        if (lineCost != null) payload["lineCost"] = lineCost
        if (entity.supplier != null) payload["supplier"] = entity.supplier
        if (entity.linkedExpenseId != null) payload["linkedExpenseId"] = entity.linkedExpenseId
        if (sign != null && (movementType == "ADJUSTMENT" || movementType == "CORRECTION")) {
            payload["sign"] = sign
        }
        enqueueMovement(farmId, entity, payload, operationId, 0)
        return entity
    }

    fun parseFactors(json: String): Map<String, String> =
        runCatching { factorsAdapter.fromJson(json) ?: emptyMap() }.getOrDefault(emptyMap())

    private suspend fun enqueueCategory(
        farmId: String,
        entity: InventoryCategoryEntity,
        payload: Map<String, Any?>,
        expectedVersion: Long,
    ) {
        val now = System.currentTimeMillis()
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.INVENTORY_CATEGORY,
            entityId = entity.id,
            op = "upsert",
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveInventoryCategoryAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
    }

    private suspend fun enqueueItem(
        farmId: String,
        entity: InventoryItemEntity,
        payload: Map<String, Any?>,
        expectedVersion: Long,
    ) {
        val now = System.currentTimeMillis()
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.INVENTORY_ITEM,
            entityId = entity.id,
            op = "upsert",
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveInventoryItemAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
    }

    private suspend fun enqueueMovement(
        farmId: String,
        entity: InventoryMovementEntity,
        payload: Map<String, Any?>,
        operationId: String,
        expectedVersion: Long,
    ) {
        val now = System.currentTimeMillis()
        val outbox = SyncOutboxEntity(
            operationId = operationId,
            farmId = farmId,
            entityType = SyncEntities.INVENTORY_MOVEMENT,
            entityId = entity.id,
            op = "upsert",
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveInventoryMovementAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
    }
}
