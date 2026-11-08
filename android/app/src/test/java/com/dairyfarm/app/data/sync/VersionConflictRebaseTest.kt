package com.dairyfarm.app.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dairyfarm.app.data.local.DairyFarmDatabase
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.entity.InventoryItemEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Documents the safe rebase strategy for sticky version_conflict receipts:
 * supersede the old operationId and enqueue a new PENDING op with expectedVersion = serverVersion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VersionConflictRebaseTest {
    private lateinit var db: DairyFarmDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DairyFarmDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun rebaseVersionConflictCreatesNewOperationWithServerExpectedVersion() = runBlocking {
        val now = 5_000L
        val itemId = "item-rebase"
        db.inventoryItemDao().upsert(
            InventoryItemEntity(
                id = itemId,
                farmId = "farm-1",
                categoryId = "cat-1",
                name = "Cotton",
                baseUnit = "kg",
                conversionFactorsJson = "{}",
                reorderLevel = "0.000",
                notes = null,
                status = "ACTIVE",
                serverVersion = 0,
                deleted = false,
                syncState = LocalSyncState.NEEDS_ATTENTION,
                createdByUserId = null,
                updatedAtMillis = now,
                createdAtMillis = now,
            ),
        )
        val oldOp = SyncOutboxEntity(
            operationId = "op-stale",
            farmId = "farm-1",
            entityType = SyncEntities.INVENTORY_ITEM,
            entityId = itemId,
            op = "upsert",
            payloadJson = """{"name":"Cotton","baseUnit":"kg"}""",
            expectedVersion = 0,
            status = OutboxStatus.NEEDS_ATTENTION,
            lastErrorCode = "version_conflict",
            lastErrorMessage = "Expected version does not match server version",
            serverVersion = 2,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        db.syncOutboxDao().insert(oldOp)

        // Mimic SyncProbeRepository.retryNeedsAttention rebase
        val row = db.syncOutboxDao().listNeedsAttention().single()
        val serverVer = requireNotNull(row.serverVersion)
        db.syncOutboxDao().update(
            row.copy(
                status = OutboxStatus.DONE,
                lastErrorCode = "superseded_rebased",
                updatedAtMillis = now + 1,
            ),
        )
        val newOpId = UUID.randomUUID().toString()
        db.syncOutboxDao().insert(
            row.copy(
                operationId = newOpId,
                expectedVersion = serverVer,
                status = OutboxStatus.PENDING,
                attemptCount = 0,
                lastErrorCode = null,
                lastErrorMessage = null,
                createdAtMillis = now + 1,
                updatedAtMillis = now + 1,
                nextAttemptAtMillis = 0,
            ),
        )
        db.inventoryItemDao().get(itemId)?.let {
            db.inventoryItemDao().upsert(it.copy(serverVersion = serverVer, updatedAtMillis = now + 1))
        }

        val due = db.syncOutboxDao().dueOperations(now + 2, 10)
        assertEquals(1, due.size)
        assertEquals(newOpId, due.first().operationId)
        assertEquals(2L, due.first().expectedVersion)
        assertNotEquals("op-stale", due.first().operationId)
        assertEquals(OutboxStatus.DONE, db.syncOutboxDao().get("op-stale")!!.status)
        assertEquals(2L, db.inventoryItemDao().get(itemId)!!.serverVersion)
        assertTrue(db.syncOutboxDao().listNeedsAttention().isEmpty())
    }
}
