package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState

@Entity(
    tableName = "inventory_categories",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "status"]),
        Index(value = ["syncState"]),
    ],
)
data class InventoryCategoryEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val name: String,
    val slug: String? = null,
    val sortOrder: Int = 0,
    val isSystemDefault: Boolean = false,
    val status: String = "ACTIVE",
    val serverVersion: Long = 0,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "inventory_items",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "categoryId"]),
        Index(value = ["farmId", "status"]),
        Index(value = ["syncState"]),
    ],
)
data class InventoryItemEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val categoryId: String,
    val name: String,
    val baseUnit: String,
    /** JSON object: entryUnit -> factor (base units per 1 entry unit). */
    val conversionFactorsJson: String = "{}",
    val reorderLevel: String = "0.000",
    val notes: String? = null,
    val status: String = "ACTIVE",
    val serverVersion: Long = 0,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val createdByUserId: String? = null,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "inventory_movements",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "itemId"]),
        Index(value = ["farmId", "businessDate"]),
        Index(value = ["activityId"]),
        Index(value = ["syncState"]),
    ],
)
data class InventoryMovementEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val itemId: String,
    val movementType: String,
    val businessDate: String,
    val entryQty: String,
    val entryUnit: String,
    val qtyDeltaBase: String,
    val unitCost: String? = null,
    val lineCost: String? = null,
    val supplier: String? = null,
    val notes: String? = null,
    val linkedExpenseId: String? = null,
    val activityId: String? = null,
    val activityLineId: String? = null,
    val operationId: String,
    val serverVersion: Long = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val createdByUserId: String? = null,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)
