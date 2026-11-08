package com.dairyfarm.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dairyfarm.app.data.local.entity.InventoryCategoryEntity
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InventoryCategoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InventoryCategoryEntity)

    @Query("SELECT * FROM inventory_categories WHERE id = :id LIMIT 1")
    suspend fun get(id: String): InventoryCategoryEntity?

    @Query(
        """
        SELECT * FROM inventory_categories
        WHERE farmId = :farmId AND deleted = 0
          AND (:includeInactive = 1 OR status = 'ACTIVE')
        ORDER BY sortOrder ASC, name COLLATE NOCASE ASC
        """,
    )
    fun observe(farmId: String, includeInactive: Boolean): Flow<List<InventoryCategoryEntity>>

    @Query("SELECT * FROM inventory_categories WHERE farmId = :farmId AND deleted = 0")
    suspend fun listAll(farmId: String): List<InventoryCategoryEntity>

    @Query("DELETE FROM inventory_categories WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface InventoryItemDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InventoryItemEntity)

    @Query("SELECT * FROM inventory_items WHERE id = :id LIMIT 1")
    suspend fun get(id: String): InventoryItemEntity?

    @Query(
        """
        SELECT * FROM inventory_items
        WHERE farmId = :farmId AND deleted = 0
          AND (:categoryId = '' OR categoryId = :categoryId)
          AND (:includeInactive = 1 OR status = 'ACTIVE')
        ORDER BY name COLLATE NOCASE ASC
        """,
    )
    fun observeFiltered(
        farmId: String,
        categoryId: String,
        includeInactive: Boolean,
    ): Flow<List<InventoryItemEntity>>

    @Query("SELECT * FROM inventory_items WHERE farmId = :farmId AND deleted = 0")
    suspend fun listAll(farmId: String): List<InventoryItemEntity>
}

@Dao
interface InventoryMovementDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InventoryMovementEntity)

    @Query("SELECT * FROM inventory_movements WHERE id = :id LIMIT 1")
    suspend fun get(id: String): InventoryMovementEntity?

    @Query(
        """
        SELECT * FROM inventory_movements
        WHERE farmId = :farmId AND itemId = :itemId
          AND deleted = 0 AND voided = 0
        ORDER BY businessDate DESC, createdAtMillis DESC
        """,
    )
    fun observeForItem(farmId: String, itemId: String): Flow<List<InventoryMovementEntity>>

    @Query(
        """
        SELECT * FROM inventory_movements
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
        """,
    )
    suspend fun listActive(farmId: String): List<InventoryMovementEntity>

    @Query(
        """
        SELECT * FROM inventory_movements
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
        """,
    )
    fun observeActive(farmId: String): Flow<List<InventoryMovementEntity>>

    @Query(
        """
        SELECT * FROM inventory_movements
        WHERE farmId = :farmId AND itemId = :itemId
          AND deleted = 0 AND voided = 0
          AND (:excludeMovementId = '' OR id != :excludeMovementId)
        """,
    )
    suspend fun listForOnHand(
        farmId: String,
        itemId: String,
        excludeMovementId: String = "",
    ): List<InventoryMovementEntity>

    @Query(
        """
        SELECT * FROM inventory_movements
        WHERE farmId = :farmId AND activityId = :activityId
        """,
    )
    suspend fun listForActivity(farmId: String, activityId: String): List<InventoryMovementEntity>
}
