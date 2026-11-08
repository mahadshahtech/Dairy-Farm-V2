package com.dairyfarm.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.dairyfarm.app.data.local.entity.CareActivityEntity
import com.dairyfarm.app.data.local.entity.CareActivityLineEntity
import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.ExpenseCategoryEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
import com.dairyfarm.app.data.local.entity.InventoryCategoryEntity
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import com.dairyfarm.app.data.local.entity.LocalSessionMetaEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.data.local.entity.SyncProbeEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Opens a **farm-scoped**, SQLCipher-encrypted Room database.
 *
 * Existing plaintext farm DB files are migrated in place via [PlaintextToSqlCipherMigrator]
 * (export → verify → atomic swap). The original file is not deleted until the encrypted
 * copy passes a smoke check. Passphrases are Keystore-backed ([FarmDbPassphraseStore]).
 */
@Singleton
class FarmDatabaseManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val mutex = Mutex()
    private val open = AtomicReference<Pair<String, DairyFarmDatabase>?>(null)
    private val passphraseStore = FarmDbPassphraseStore(context)

    suspend fun dbForFarm(farmId: String): DairyFarmDatabase = mutex.withLock {
        val current = open.get()
        if (current != null && current.first == farmId) {
            return current.second
        }
        current?.second?.close()

        val name = dbName(farmId)
        val dbFile = context.getDatabasePath(name)
        val passphraseUtf8 = passphraseStore.getOrCreatePassphraseUtf8(farmId)
        migratePlaintextIfNeeded(dbFile, passphraseUtf8)

        PlaintextToSqlCipherMigrator.ensureNativeLoaded()
        val factory = SupportOpenHelperFactory(passphraseUtf8.copyOf())
        val db = Room.databaseBuilder(
            context,
            DairyFarmDatabase::class.java,
            name,
        )
            .openHelperFactory(factory)
            .addMigrations(*RoomMigrations.ALL)
            .build()
        open.set(farmId to db)
        db
    }

    private fun migratePlaintextIfNeeded(dbFile: File, passphrase: ByteArray) {
        when (val result = PlaintextToSqlCipherMigrator.migrateIfPlaintext(dbFile, passphrase)) {
            is PlaintextToSqlCipherMigrator.MigrationResult.Failed -> {
                throw IllegalStateException(
                    "Farm DB encryption migration failed without destroying plaintext: ${result.reason}",
                )
            }
            else -> Unit
        }
    }

    suspend fun bindSession(
        farmId: String,
        userId: String,
        membershipId: String,
        role: String,
    ) {
        val db = dbForFarm(farmId)
        db.localSessionMetaDao().upsert(
            LocalSessionMetaEntity(
                farmId = farmId,
                userId = userId,
                membershipId = membershipId,
                role = role,
                boundAtMillis = System.currentTimeMillis(),
            ),
        )
        if (db.syncStateDao().get(farmId) == null) {
            db.syncStateDao().upsert(
                com.dairyfarm.app.data.local.entity.SyncStateEntity(farmId = farmId),
            )
        }
    }

    suspend fun saveProbeAndOutbox(farmId: String, probe: SyncProbeEntity, outbox: SyncOutboxEntity) {
        val db = dbForFarm(farmId)
        require(probe.farmId == farmId && outbox.farmId == farmId) {
            "Cross-farm write blocked"
        }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.syncProbeDao().upsert(probe)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveCustomerAndOutbox(
        farmId: String,
        customer: CustomerEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(customer.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.customerDao().upsert(customer)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveSaleAndOutboxes(
        farmId: String,
        sale: MilkSaleEntity,
        payment: CustomerPaymentEntity?,
        outboxes: List<SyncOutboxEntity>,
    ) {
        val db = dbForFarm(farmId)
        require(sale.farmId == farmId) { "Cross-farm write blocked" }
        payment?.let { require(it.farmId == farmId) { "Cross-farm write blocked" } }
        outboxes.forEach { require(it.farmId == farmId) { "Cross-farm write blocked" } }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.milkSaleDao().upsert(sale)
            payment?.let { db.customerPaymentDao().upsert(it) }
            outboxes.forEach { db.syncOutboxDao().insert(it) }
        }
    }

    suspend fun savePaymentAndOutbox(
        farmId: String,
        payment: CustomerPaymentEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(payment.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.customerPaymentDao().upsert(payment)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveCategoryAndOutbox(
        farmId: String,
        category: ExpenseCategoryEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(category.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.expenseCategoryDao().upsert(category)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveExpenseAndOutbox(
        farmId: String,
        expense: ExpenseEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(expense.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.expenseDao().upsert(expense)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveCattleAndOutbox(
        farmId: String,
        cattle: com.dairyfarm.app.data.local.entity.CattleEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(cattle.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.cattleDao().upsert(cattle)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveProductionAndOutbox(
        farmId: String,
        production: com.dairyfarm.app.data.local.entity.MilkProductionEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(production.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.milkProductionDao().upsert(production)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveInventoryCategoryAndOutbox(
        farmId: String,
        category: InventoryCategoryEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(category.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.inventoryCategoryDao().upsert(category)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveInventoryItemAndOutbox(
        farmId: String,
        item: InventoryItemEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(item.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.inventoryItemDao().upsert(item)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveInventoryMovementAndOutbox(
        farmId: String,
        movement: InventoryMovementEntity,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(movement.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.inventoryMovementDao().upsert(movement)
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveCareActivityCreate(
        farmId: String,
        activity: CareActivityEntity,
        lines: List<CareActivityLineEntity>,
        movements: List<InventoryMovementEntity>,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(activity.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        lines.forEach { require(it.farmId == farmId) { "Cross-farm write blocked" } }
        movements.forEach { require(it.farmId == farmId) { "Cross-farm write blocked" } }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.careActivityDao().upsert(activity)
            db.careActivityLineDao().upsertAll(lines)
            movements.forEach { db.inventoryMovementDao().upsert(it) }
            db.syncOutboxDao().insert(outbox)
        }
    }

    suspend fun saveCareActivityVoid(
        farmId: String,
        activity: CareActivityEntity,
        lines: List<CareActivityLineEntity>,
        movements: List<InventoryMovementEntity>,
        outbox: SyncOutboxEntity,
    ) {
        val db = dbForFarm(farmId)
        require(activity.farmId == farmId && outbox.farmId == farmId) { "Cross-farm write blocked" }
        assertSessionFarm(farmId)
        db.withTransaction {
            db.careActivityDao().upsert(activity)
            lines.forEach { db.careActivityLineDao().upsert(it) }
            movements.forEach { db.inventoryMovementDao().upsert(it) }
            db.syncOutboxDao().insert(outbox)
        }
    }

    private suspend fun assertSessionFarm(farmId: String) {
        val db = dbForFarm(farmId)
        val meta = db.localSessionMetaDao().get()
        require(meta == null || meta.farmId == farmId) {
            "Session/farm mismatch"
        }
    }

    /** Close open handle without deleting the file (preserve unsynced offline data). */
    suspend fun closeFarm(farmId: String) = mutex.withLock {
        val current = open.get()
        if (current?.first == farmId) {
            current.second.close()
            open.set(null)
        }
    }

    /**
     * Closes and deletes the farm database. Call only when discarding local data
     * after explicit confirmation or forced account isolation.
     */
    suspend fun wipeFarm(farmId: String) = mutex.withLock {
        val current = open.get()
        if (current?.first == farmId) {
            current.second.close()
            open.set(null)
        }
        val name = dbName(farmId)
        context.deleteDatabase(name)
        File(context.getDatabasePath(name).parentFile, "$name-shm").delete()
        File(context.getDatabasePath(name).parentFile, "$name-wal").delete()
        File(context.getDatabasePath(name).parentFile, "$name-journal").delete()
        File(context.getDatabasePath(name).parentFile, "$name.pre_sqlcipher").delete()
        File(context.getDatabasePath(name).parentFile, "$name.enc.tmp").delete()
        passphraseStore.clearPassphrase(farmId)
    }

    suspend fun wipeCurrentIfAny() {
        mutex.withLock {
            val current = open.getAndSet(null) ?: return@withLock
            val farmId = current.first
            current.second.close()
            context.deleteDatabase(dbName(farmId))
            passphraseStore.clearPassphrase(farmId)
        }
    }

    fun currentFarmId(): String? = open.get()?.first

    private fun dbName(farmId: String): String = "dairyfarm_farm_${farmId.replace("-", "")}.db"
}
