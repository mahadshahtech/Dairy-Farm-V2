package com.dairyfarm.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Non-destructive upgrade proofs: Phase 2 → 3 → 4 schema steps must keep
 * sync cursors, outbox rows, and business records.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomMigrationTest {

    @Test
    fun migrate1To2_preservesSyncStateOutboxAndProbes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "mig_1_2.db"
        context.deleteDatabase(name)

        openRaw(context, name, version = 1) { db ->
            createV1Schema(db)
            db.execSQL(
                """
                INSERT INTO sync_outbox (
                  operationId, farmId, entityType, entityId, op, payloadJson,
                  expectedVersion, status, attemptCount, createdAtMillis, updatedAtMillis, nextAttemptAtMillis
                ) VALUES (
                  'op-keep', 'farm-1', 'sync_probe', 'probe-1', 'upsert', '{"title":"x"}',
                  0, 'PENDING', 0, 1000, 1000, 0
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO sync_state (farmId, pullCursor, lastSuccessfulSyncAtMillis, lastErrorMessage, isSyncing)
                VALUES ('farm-1', 42, 2000, NULL, 0)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO sync_probes (
                  id, farmId, title, body, serverVersion, deleted, syncState, updatedAtMillis, createdAtMillis
                ) VALUES (
                  'probe-1', 'farm-1', 'Keep me', 'body', 1, 0, 'SYNCED', 1000, 1000
                )
                """.trimIndent(),
            )
        }

        val room = Room.databaseBuilder(context, DairyFarmDatabase::class.java, name)
            .addMigrations(*RoomMigrations.ALL)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                assertEquals(42L, room.syncStateDao().get("farm-1")!!.pullCursor)
                assertEquals(1, room.syncOutboxDao().dueOperations(2000, 10).size)
                assertEquals("Keep me", room.syncProbeDao().get("probe-1")!!.title)
                assertTrue(room.customerDao().listAll("farm-1").isEmpty())
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun migrate2To3_preservesCustomersSalesPaymentsAndPendingOutbox() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "mig_2_3.db"
        context.deleteDatabase(name)

        openRaw(context, name, version = 2) { db ->
            createV1Schema(db)
            RoomMigrations.MIGRATION_1_2.migrate(db)
            db.execSQL(
                """
                INSERT INTO customers (
                  id, farmId, name, phone, address, notes, status, defaultMilkRate,
                  serverVersion, deleted, syncState, updatedAtMillis, createdAtMillis
                ) VALUES (
                  'cust-1', 'farm-1', 'Ahmed', '0300', NULL, NULL, 'ACTIVE', '180.00',
                  1, 0, 'SYNCED', 3000, 3000
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO milk_sales (
                  id, farmId, customerId, saleDate, litres, rate, amount, saleType, notes,
                  linkedPaymentId, serverVersion, voided, deleted, syncState, updatedAtMillis, createdAtMillis
                ) VALUES (
                  'sale-1', 'farm-1', 'cust-1', '2026-10-20', '10.000', '180.00', '1800.00', 'CREDIT', NULL,
                  NULL, 1, 0, 0, 'SYNCED', 3000, 3000
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO customer_payments (
                  id, farmId, customerId, milkSaleId, paidOn, amount, method, notes,
                  serverVersion, voided, deleted, syncState, updatedAtMillis, createdAtMillis
                ) VALUES (
                  'pay-1', 'farm-1', 'cust-1', NULL, '2026-10-21', '500.00', 'CASH', NULL,
                  1, 0, 0, 'SAVED_OFFLINE', 3000, 3000
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO sync_outbox (
                  operationId, farmId, entityType, entityId, op, payloadJson,
                  expectedVersion, status, attemptCount, createdAtMillis, updatedAtMillis, nextAttemptAtMillis
                ) VALUES (
                  'op-sale', 'farm-1', 'milk_sale', 'sale-1', 'upsert', '{}',
                  1, 'PENDING', 0, 3000, 3000, 0
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO sync_state (farmId, pullCursor, lastSuccessfulSyncAtMillis, lastErrorMessage, isSyncing)
                VALUES ('farm-1', 99, NULL, NULL, 0)
                """.trimIndent(),
            )
        }

        val room = Room.databaseBuilder(context, DairyFarmDatabase::class.java, name)
            .addMigrations(*RoomMigrations.ALL)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                assertEquals("Ahmed", room.customerDao().get("cust-1")!!.name)
                assertEquals("1800.00", room.milkSaleDao().get("sale-1")!!.amount)
                assertEquals("500.00", room.customerPaymentDao().get("pay-1")!!.amount)
                assertEquals(99L, room.syncStateDao().get("farm-1")!!.pullCursor)
                assertEquals(1, room.syncOutboxDao().dueOperations(4000, 10).size)
                assertEquals(0, room.expenseCategoryDao().count("farm-1"))
                assertNotNull(room.expenseDao())
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun migrate4To5_preservesCattleAndAddsCareTables() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "mig_4_5.db"
        context.deleteDatabase(name)

        openRaw(context, name, version = 4) { db ->
            createV1Schema(db)
            RoomMigrations.MIGRATION_1_2.migrate(db)
            RoomMigrations.MIGRATION_2_3.migrate(db)
            RoomMigrations.MIGRATION_3_4.migrate(db)
            db.execSQL(
                """
                INSERT INTO cattle (
                  id, farmId, tag, name, animalType, breed, dateOfBirth, estimatedAgeYears,
                  acquisitionDate, acquisitionCost, gender, lactationStatus, productionStatus,
                  weightKg, notes, identificationDetails, status,
                  photoLocalPath, photoRemoteKey, photoContentType, photoUploadState,
                  serverVersion, deleted, syncState, updatedAtMillis, createdAtMillis
                ) VALUES (
                  'cow-1', 'farm-1', 'C-1', 'Ganga', 'COW', NULL, NULL, NULL,
                  NULL, NULL, 'FEMALE', NULL, NULL,
                  NULL, NULL, NULL, 'ACTIVE',
                  NULL, NULL, NULL, 'NONE',
                  1, 0, 'SYNCED', 5000, 5000
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO sync_state (farmId, pullCursor, lastSuccessfulSyncAtMillis, lastErrorMessage, isSyncing)
                VALUES ('farm-1', 200, NULL, NULL, 0)
                """.trimIndent(),
            )
        }

        val room = Room.databaseBuilder(context, DairyFarmDatabase::class.java, name)
            .addMigrations(*RoomMigrations.ALL)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                assertEquals("C-1", room.cattleDao().get("cow-1")!!.tag)
                assertEquals(200L, room.syncStateDao().get("farm-1")!!.pullCursor)
                assertTrue(room.feedTypeDao().listAll("farm-1").isEmpty())
                assertNotNull(room.healthEventDao())
                assertNotNull(room.breedingEventDao())
                assertNotNull(room.localAlertStateDao())
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun migrate3To4_preservesExpensesAndAddsCattleTables() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "mig_3_4.db"
        context.deleteDatabase(name)

        openRaw(context, name, version = 3) { db ->
            createV1Schema(db)
            RoomMigrations.MIGRATION_1_2.migrate(db)
            RoomMigrations.MIGRATION_2_3.migrate(db)
            db.execSQL(
                """
                INSERT INTO expense_categories (
                  id, farmId, name, sortOrder, isSystemDefault, status,
                  serverVersion, deleted, syncState, updatedAtMillis, createdAtMillis
                ) VALUES (
                  'cat-1', 'farm-1', 'Feed', 0, 1, 'ACTIVE',
                  1, 0, 'SYNCED', 4000, 4000
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO sync_state (farmId, pullCursor, lastSuccessfulSyncAtMillis, lastErrorMessage, isSyncing)
                VALUES ('farm-1', 120, NULL, NULL, 0)
                """.trimIndent(),
            )
        }

        val room = Room.databaseBuilder(context, DairyFarmDatabase::class.java, name)
            .addMigrations(*RoomMigrations.ALL)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                assertEquals("Feed", room.expenseCategoryDao().get("cat-1")!!.name)
                assertEquals(120L, room.syncStateDao().get("farm-1")!!.pullCursor)
                assertTrue(room.cattleDao().listAll("farm-1").isEmpty())
                assertNotNull(room.milkProductionDao())
            }
        } finally {
            room.close()
        }
    }

    private fun openRaw(context: Context, name: String, version: Int, block: (SupportSQLiteDatabase) -> Unit) {
        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(
                object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        // Schema applied by caller for controlled versions
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        try {
            block(db)
        } finally {
            // Set user_version so Room sees the intended starting version
            db.execSQL("PRAGMA user_version = $version")
            db.close()
            helper.close()
        }
    }

    private fun createV1Schema(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_outbox (
              operationId TEXT NOT NULL PRIMARY KEY,
              farmId TEXT NOT NULL,
              entityType TEXT NOT NULL,
              entityId TEXT NOT NULL,
              op TEXT NOT NULL,
              payloadJson TEXT,
              expectedVersion INTEGER,
              status TEXT NOT NULL,
              attemptCount INTEGER NOT NULL,
              lastErrorCode TEXT,
              lastErrorMessage TEXT,
              serverVersion INTEGER,
              serverRecordJson TEXT,
              createdAtMillis INTEGER NOT NULL,
              updatedAtMillis INTEGER NOT NULL,
              nextAttemptAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_outbox_status_createdAtMillis ON sync_outbox (status, createdAtMillis)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_outbox_entityType_entityId ON sync_outbox (entityType, entityId)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_state (
              farmId TEXT NOT NULL PRIMARY KEY,
              pullCursor INTEGER NOT NULL,
              lastSuccessfulSyncAtMillis INTEGER,
              lastErrorMessage TEXT,
              isSyncing INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_probes (
              id TEXT NOT NULL PRIMARY KEY,
              farmId TEXT NOT NULL,
              title TEXT NOT NULL,
              body TEXT NOT NULL,
              serverVersion INTEGER NOT NULL,
              deleted INTEGER NOT NULL,
              syncState TEXT NOT NULL,
              updatedAtMillis INTEGER NOT NULL,
              createdAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_probes_farmId ON sync_probes (farmId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_probes_syncState ON sync_probes (syncState)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS local_session_meta (
              id INTEGER NOT NULL PRIMARY KEY,
              farmId TEXT NOT NULL,
              userId TEXT NOT NULL,
              membershipId TEXT NOT NULL,
              role TEXT NOT NULL,
              boundAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }
}
