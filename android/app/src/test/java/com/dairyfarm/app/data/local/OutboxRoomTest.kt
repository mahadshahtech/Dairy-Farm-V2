package com.dairyfarm.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.data.local.entity.SyncProbeEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OutboxRoomTest {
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
    fun outboxSurvivesAndIsReadableAfterWrite() = runBlocking {
        val now = 1_000L
        val probe = SyncProbeEntity(
            id = "probe-1",
            farmId = "farm-1",
            title = "Offline note",
            body = "body",
            serverVersion = 0,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = now,
        )
        val outbox = SyncOutboxEntity(
            operationId = "op-1",
            farmId = "farm-1",
            entityType = "sync_probe",
            entityId = "probe-1",
            op = "upsert",
            payloadJson = """{"title":"Offline note","body":"body"}""",
            expectedVersion = 0,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )

        db.syncProbeDao().upsert(probe)
        db.syncOutboxDao().insert(outbox)

        // Simulate "process death" by reading from the same durable Room store
        val due = db.syncOutboxDao().dueOperations(now = now + 1, limit = 10)
        assertEquals(1, due.size)
        assertEquals("op-1", due.first().operationId)
        assertNotNull(db.syncProbeDao().get("probe-1"))
    }

    @Test
    fun conflictMarkedNeedsAttentionRemainsRecoverable() = runBlocking {
        val now = 2_000L
        db.syncOutboxDao().insert(
            SyncOutboxEntity(
                operationId = "op-conflict",
                farmId = "farm-1",
                entityType = "sync_probe",
                entityId = "probe-2",
                op = "upsert",
                payloadJson = "{}",
                expectedVersion = 0,
                status = OutboxStatus.NEEDS_ATTENTION,
                lastErrorCode = "version_conflict",
                lastErrorMessage = "Expected version does not match server version",
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
        )
        assertEquals(1, db.syncOutboxDao().countUnresolved())
        // Conflicts are not auto-due; only explicit retry re-queues them.
        assertEquals(0, db.syncOutboxDao().dueOperations(now + 5, 10).size)
        db.syncOutboxDao().retryAllNeedsAttention(now + 5)
        val due = db.syncOutboxDao().dueOperations(now + 5, 10)
        assertEquals(OutboxStatus.PENDING, due.first().status)
    }

    @Test
    fun needsAttentionIsNotAutoDueUntilRetried() = runBlocking {
        val now = 3_000L
        db.syncOutboxDao().insert(
            SyncOutboxEntity(
                operationId = "op-attn",
                farmId = "farm-1",
                entityType = "inventory_item",
                entityId = "item-1",
                op = "upsert",
                payloadJson = "{}",
                expectedVersion = 0,
                status = OutboxStatus.NEEDS_ATTENTION,
                lastErrorCode = "version_conflict",
                serverVersion = 2,
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
        )
        assertEquals(0, db.syncOutboxDao().dueOperations(now + 1, 10).size)
        assertEquals(1, db.syncOutboxDao().listNeedsAttention().size)
    }
}
