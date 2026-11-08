package com.dairyfarm.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dairyfarm.app.data.local.entity.BreedingEventEntity
import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.ExpenseCategoryEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
import com.dairyfarm.app.data.local.entity.FeedConsumptionEntity
import com.dairyfarm.app.data.local.entity.FeedTypeEntity
import com.dairyfarm.app.data.local.entity.HealthEventEntity
import com.dairyfarm.app.data.local.entity.LocalAlertStateEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CustomerEntity)

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun get(id: String): CustomerEntity?

    @Query(
        """
        SELECT * FROM customers
        WHERE farmId = :farmId AND deleted = 0
          AND (:status = 'ALL' OR status = :status)
          AND (
            :q = '' OR name LIKE '%' || :q || '%' OR IFNULL(phone, '') LIKE '%' || :q || '%'
          )
        ORDER BY name COLLATE NOCASE ASC
        """,
    )
    fun observeFiltered(farmId: String, status: String, q: String): Flow<List<CustomerEntity>>

    @Query(
        """
        SELECT * FROM customers
        WHERE farmId = :farmId AND deleted = 0 AND status = 'ACTIVE'
        ORDER BY name COLLATE NOCASE ASC
        """,
    )
    fun observeActive(farmId: String): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE farmId = :farmId AND deleted = 0")
    suspend fun listAll(farmId: String): List<CustomerEntity>
}

@Dao
interface MilkSaleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MilkSaleEntity)

    @Query("SELECT * FROM milk_sales WHERE id = :id LIMIT 1")
    suspend fun get(id: String): MilkSaleEntity?

    @Query(
        """
        SELECT * FROM milk_sales
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND (:customerId = '' OR customerId = :customerId)
          AND (:fromDate = '' OR saleDate >= :fromDate)
          AND (:toDate = '' OR saleDate <= :toDate)
        ORDER BY saleDate DESC, updatedAtMillis DESC
        """,
    )
    fun observeFiltered(
        farmId: String,
        customerId: String,
        fromDate: String,
        toDate: String,
    ): Flow<List<MilkSaleEntity>>

    @Query(
        """
        SELECT * FROM milk_sales
        WHERE farmId = :farmId AND customerId = :customerId
          AND deleted = 0 AND voided = 0
        ORDER BY saleDate DESC
        """,
    )
    fun observeForCustomer(farmId: String, customerId: String): Flow<List<MilkSaleEntity>>

    @Query(
        """
        SELECT * FROM milk_sales
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND customerId = :customerId
        """,
    )
    suspend fun listForCustomer(farmId: String, customerId: String): List<MilkSaleEntity>

    @Query(
        """
        SELECT * FROM milk_sales
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND saleDate >= :fromDate AND saleDate <= :toDate
        """,
    )
    suspend fun listInRange(farmId: String, fromDate: String, toDate: String): List<MilkSaleEntity>
}

@Dao
interface CustomerPaymentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CustomerPaymentEntity)

    @Query("SELECT * FROM customer_payments WHERE id = :id LIMIT 1")
    suspend fun get(id: String): CustomerPaymentEntity?

    @Query(
        """
        SELECT * FROM customer_payments
        WHERE farmId = :farmId AND customerId = :customerId
          AND deleted = 0 AND voided = 0
        ORDER BY paidOn DESC, updatedAtMillis DESC
        """,
    )
    fun observeForCustomer(farmId: String, customerId: String): Flow<List<CustomerPaymentEntity>>

    @Query(
        """
        SELECT * FROM customer_payments
        WHERE farmId = :farmId AND customerId = :customerId
          AND deleted = 0 AND voided = 0
        """,
    )
    suspend fun listForCustomer(farmId: String, customerId: String): List<CustomerPaymentEntity>
}

@Dao
interface ExpenseCategoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ExpenseCategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ExpenseCategoryEntity>)

    @Query("SELECT * FROM expense_categories WHERE id = :id LIMIT 1")
    suspend fun get(id: String): ExpenseCategoryEntity?

    @Query(
        """
        SELECT * FROM expense_categories
        WHERE farmId = :farmId AND deleted = 0
          AND (:includeInactive = 1 OR status = 'ACTIVE')
        ORDER BY sortOrder ASC, name COLLATE NOCASE ASC
        """,
    )
    fun observe(farmId: String, includeInactive: Boolean): Flow<List<ExpenseCategoryEntity>>

    @Query(
        """
        SELECT * FROM expense_categories
        WHERE farmId = :farmId AND deleted = 0
        ORDER BY sortOrder ASC, name COLLATE NOCASE ASC
        """,
    )
    suspend fun listAll(farmId: String): List<ExpenseCategoryEntity>

    @Query("SELECT COUNT(*) FROM expense_categories WHERE farmId = :farmId AND deleted = 0")
    suspend fun count(farmId: String): Int

    @Query(
        """
        SELECT * FROM expense_categories
        WHERE farmId = :farmId AND name = :name AND deleted = 0
        """,
    )
    suspend fun listByName(farmId: String, name: String): List<ExpenseCategoryEntity>

    @Query("DELETE FROM expense_categories WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ExpenseDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ExpenseEntity)

    @Query("SELECT * FROM expenses WHERE id = :id LIMIT 1")
    suspend fun get(id: String): ExpenseEntity?

    @Query(
        """
        SELECT * FROM expenses
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND (:categoryId = '' OR categoryId = :categoryId)
          AND (:fromDate = '' OR expenseDate >= :fromDate)
          AND (:toDate = '' OR expenseDate <= :toDate)
          AND (
            :q = '' OR description LIKE '%' || :q || '%' OR IFNULL(notes, '') LIKE '%' || :q || '%'
          )
        ORDER BY expenseDate DESC, updatedAtMillis DESC
        """,
    )
    fun observeFiltered(
        farmId: String,
        categoryId: String,
        fromDate: String,
        toDate: String,
        q: String,
    ): Flow<List<ExpenseEntity>>

    @Query(
        """
        SELECT * FROM expenses
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND expenseDate >= :fromDate AND expenseDate <= :toDate
        """,
    )
    suspend fun listInRange(farmId: String, fromDate: String, toDate: String): List<ExpenseEntity>

    @Query(
        """
        SELECT * FROM expenses
        WHERE farmId = :farmId
          AND receiptUploadState IN ('PENDING', 'FAILED')
          AND receiptLocalPath IS NOT NULL
          AND deleted = 0
        ORDER BY updatedAtMillis ASC
        LIMIT :limit
        """,
    )
    suspend fun pendingReceiptUploads(farmId: String, limit: Int): List<ExpenseEntity>

    @Query(
        """
        UPDATE expenses SET categoryId = :newCategoryId, updatedAtMillis = :now
        WHERE farmId = :farmId AND categoryId = :oldCategoryId
        """,
    )
    suspend fun remapCategory(farmId: String, oldCategoryId: String, newCategoryId: String, now: Long)

    @Query(
        """
        SELECT COUNT(*) FROM expenses
        WHERE farmId = :farmId AND receiptUploadState IN ('PENDING', 'FAILED', 'UPLOADING')
        """,
    )
    suspend fun countPendingReceipts(farmId: String): Int
}

@Dao
interface CattleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CattleEntity)

    @Query("SELECT * FROM cattle WHERE id = :id LIMIT 1")
    suspend fun get(id: String): CattleEntity?

    @Query(
        """
        SELECT * FROM cattle
        WHERE farmId = :farmId AND deleted = 0
          AND (:includeArchived = 1 OR status != 'ARCHIVED')
        ORDER BY tag COLLATE NOCASE ASC
        """,
    )
    fun observe(farmId: String, includeArchived: Boolean): Flow<List<CattleEntity>>

    @Query(
        """
        SELECT * FROM cattle
        WHERE farmId = :farmId AND deleted = 0
        ORDER BY tag COLLATE NOCASE ASC
        """,
    )
    suspend fun listAll(farmId: String): List<CattleEntity>

    @Query(
        """
        SELECT * FROM cattle
        WHERE farmId = :farmId AND deleted = 0 AND status IN ('ACTIVE', 'DRY')
          AND tag = :tag AND id != :excludeId
        LIMIT 1
        """,
    )
    suspend fun findActiveTagConflict(
        farmId: String,
        tag: String,
        excludeId: String,
    ): CattleEntity?

    @Query(
        """
        SELECT COUNT(*) FROM cattle
        WHERE farmId = :farmId AND deleted = 0 AND status = 'ACTIVE'
        """,
    )
    suspend fun countActive(farmId: String): Int

    @Query(
        """
        SELECT * FROM cattle
        WHERE farmId = :farmId
          AND photoUploadState IN ('PENDING', 'FAILED')
          AND photoLocalPath IS NOT NULL
          AND deleted = 0
        ORDER BY updatedAtMillis ASC
        LIMIT :limit
        """,
    )
    suspend fun pendingPhotoUploads(farmId: String, limit: Int): List<CattleEntity>

    @Query(
        """
        SELECT COUNT(*) FROM cattle
        WHERE farmId = :farmId AND photoUploadState IN ('PENDING', 'FAILED', 'UPLOADING')
        """,
    )
    suspend fun countPendingPhotos(farmId: String): Int
}

@Dao
interface MilkProductionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MilkProductionEntity)

    @Query("SELECT * FROM milk_productions WHERE id = :id LIMIT 1")
    suspend fun get(id: String): MilkProductionEntity?

    @Query(
        """
        SELECT * FROM milk_productions
        WHERE farmId = :farmId AND cattleId = :cattleId
          AND deleted = 0 AND voided = 0
        ORDER BY productionDate DESC, session ASC
        """,
    )
    fun observeForCattle(farmId: String, cattleId: String): Flow<List<MilkProductionEntity>>

    @Query(
        """
        SELECT * FROM milk_productions
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND productionDate >= :fromDate AND productionDate <= :toDate
        ORDER BY productionDate ASC, session ASC
        """,
    )
    suspend fun listInRange(farmId: String, fromDate: String, toDate: String): List<MilkProductionEntity>

    @Query(
        """
        SELECT * FROM milk_productions
        WHERE farmId = :farmId AND cattleId = :cattleId
          AND productionDate = :productionDate AND session = :session
          AND deleted = 0 AND voided = 0 AND id != :excludeId
        LIMIT 1
        """,
    )
    suspend fun findSessionConflict(
        farmId: String,
        cattleId: String,
        productionDate: String,
        session: String,
        excludeId: String,
    ): MilkProductionEntity?

    @Query(
        """
        SELECT * FROM milk_productions
        WHERE farmId = :farmId AND productionDate = :date
          AND deleted = 0 AND voided = 0
        ORDER BY session ASC
        """,
    )
    suspend fun listForDate(farmId: String, date: String): List<MilkProductionEntity>
}

@Dao
interface FeedTypeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FeedTypeEntity)

    @Query("SELECT * FROM feed_types WHERE id = :id LIMIT 1")
    suspend fun get(id: String): FeedTypeEntity?

    @Query(
        """
        SELECT * FROM feed_types
        WHERE farmId = :farmId AND deleted = 0
        ORDER BY name COLLATE NOCASE ASC
        """,
    )
    fun observe(farmId: String): Flow<List<FeedTypeEntity>>

    @Query("SELECT * FROM feed_types WHERE farmId = :farmId AND deleted = 0")
    suspend fun listAll(farmId: String): List<FeedTypeEntity>
}

@Dao
interface FeedConsumptionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FeedConsumptionEntity)

    @Query("SELECT * FROM feed_consumptions WHERE id = :id LIMIT 1")
    suspend fun get(id: String): FeedConsumptionEntity?

    @Query(
        """
        SELECT * FROM feed_consumptions
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
        ORDER BY consumedOn DESC
        """,
    )
    fun observe(farmId: String): Flow<List<FeedConsumptionEntity>>

    @Query(
        """
        SELECT * FROM feed_consumptions
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND consumedOn >= :fromDate AND consumedOn <= :toDate
        """,
    )
    suspend fun listInRange(farmId: String, fromDate: String, toDate: String): List<FeedConsumptionEntity>
}

@Dao
interface HealthEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: HealthEventEntity)

    @Query("SELECT * FROM health_events WHERE id = :id LIMIT 1")
    suspend fun get(id: String): HealthEventEntity?

    @Query(
        """
        SELECT * FROM health_events
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND (:cattleId IS NULL OR cattleId = :cattleId)
        ORDER BY eventDate DESC
        """,
    )
    fun observe(farmId: String, cattleId: String?): Flow<List<HealthEventEntity>>

    @Query(
        """
        SELECT * FROM health_events
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
        """,
    )
    suspend fun listAll(farmId: String): List<HealthEventEntity>
}

@Dao
interface BreedingEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BreedingEventEntity)

    @Query("SELECT * FROM breeding_events WHERE id = :id LIMIT 1")
    suspend fun get(id: String): BreedingEventEntity?

    @Query(
        """
        SELECT * FROM breeding_events
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
          AND (:cattleId IS NULL OR cattleId = :cattleId)
        ORDER BY eventDate DESC
        """,
    )
    fun observe(farmId: String, cattleId: String?): Flow<List<BreedingEventEntity>>

    @Query(
        """
        SELECT * FROM breeding_events
        WHERE farmId = :farmId AND deleted = 0 AND voided = 0
        """,
    )
    suspend fun listAll(farmId: String): List<BreedingEventEntity>
}

@Dao
interface LocalAlertStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocalAlertStateEntity)

    @Query("SELECT * FROM local_alert_states WHERE farmId = :farmId")
    suspend fun listForFarm(farmId: String): List<LocalAlertStateEntity>

    @Query(
        """
        SELECT * FROM local_alert_states
        WHERE farmId = :farmId AND alertKey = :alertKey LIMIT 1
        """,
    )
    suspend fun get(farmId: String, alertKey: String): LocalAlertStateEntity?
}
