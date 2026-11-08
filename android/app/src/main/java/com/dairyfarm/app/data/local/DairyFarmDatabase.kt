package com.dairyfarm.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.dairyfarm.app.data.local.dao.BreedingEventDao
import com.dairyfarm.app.data.local.dao.CareActivityDao
import com.dairyfarm.app.data.local.dao.CareActivityLineDao
import com.dairyfarm.app.data.local.dao.CattleDao
import com.dairyfarm.app.data.local.dao.CustomerDao
import com.dairyfarm.app.data.local.dao.CustomerPaymentDao
import com.dairyfarm.app.data.local.dao.ExpenseCategoryDao
import com.dairyfarm.app.data.local.dao.ExpenseDao
import com.dairyfarm.app.data.local.dao.FeedConsumptionDao
import com.dairyfarm.app.data.local.dao.FeedTypeDao
import com.dairyfarm.app.data.local.dao.HealthEventDao
import com.dairyfarm.app.data.local.dao.InventoryCategoryDao
import com.dairyfarm.app.data.local.dao.InventoryItemDao
import com.dairyfarm.app.data.local.dao.InventoryMovementDao
import com.dairyfarm.app.data.local.dao.LocalAlertStateDao
import com.dairyfarm.app.data.local.dao.LocalSessionMetaDao
import com.dairyfarm.app.data.local.dao.MilkProductionDao
import com.dairyfarm.app.data.local.dao.MilkSaleDao
import com.dairyfarm.app.data.local.dao.SyncOutboxDao
import com.dairyfarm.app.data.local.dao.SyncProbeDao
import com.dairyfarm.app.data.local.dao.SyncStateDao
import com.dairyfarm.app.data.local.entity.BreedingEventEntity
import com.dairyfarm.app.data.local.entity.CareActivityEntity
import com.dairyfarm.app.data.local.entity.CareActivityLineEntity
import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.ExpenseCategoryEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
import com.dairyfarm.app.data.local.entity.FeedConsumptionEntity
import com.dairyfarm.app.data.local.entity.FeedTypeEntity
import com.dairyfarm.app.data.local.entity.HealthEventEntity
import com.dairyfarm.app.data.local.entity.InventoryCategoryEntity
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import com.dairyfarm.app.data.local.entity.LocalAlertStateEntity
import com.dairyfarm.app.data.local.entity.LocalSessionMetaEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.data.local.entity.SyncProbeEntity
import com.dairyfarm.app.data.local.entity.SyncStateEntity

@Database(
    entities = [
        SyncOutboxEntity::class,
        SyncStateEntity::class,
        SyncProbeEntity::class,
        LocalSessionMetaEntity::class,
        CustomerEntity::class,
        MilkSaleEntity::class,
        CustomerPaymentEntity::class,
        ExpenseCategoryEntity::class,
        ExpenseEntity::class,
        CattleEntity::class,
        MilkProductionEntity::class,
        FeedTypeEntity::class,
        FeedConsumptionEntity::class,
        HealthEventEntity::class,
        BreedingEventEntity::class,
        LocalAlertStateEntity::class,
        InventoryCategoryEntity::class,
        InventoryItemEntity::class,
        InventoryMovementEntity::class,
        CareActivityEntity::class,
        CareActivityLineEntity::class,
    ],
    version = 7,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class DairyFarmDatabase : RoomDatabase() {
    abstract fun syncOutboxDao(): SyncOutboxDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun syncProbeDao(): SyncProbeDao
    abstract fun localSessionMetaDao(): LocalSessionMetaDao
    abstract fun customerDao(): CustomerDao
    abstract fun milkSaleDao(): MilkSaleDao
    abstract fun customerPaymentDao(): CustomerPaymentDao
    abstract fun expenseCategoryDao(): ExpenseCategoryDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun cattleDao(): CattleDao
    abstract fun milkProductionDao(): MilkProductionDao
    abstract fun feedTypeDao(): FeedTypeDao
    abstract fun feedConsumptionDao(): FeedConsumptionDao
    abstract fun healthEventDao(): HealthEventDao
    abstract fun breedingEventDao(): BreedingEventDao
    abstract fun localAlertStateDao(): LocalAlertStateDao
    abstract fun inventoryCategoryDao(): InventoryCategoryDao
    abstract fun inventoryItemDao(): InventoryItemDao
    abstract fun inventoryMovementDao(): InventoryMovementDao
    abstract fun careActivityDao(): CareActivityDao
    abstract fun careActivityLineDao(): CareActivityLineDao
}
