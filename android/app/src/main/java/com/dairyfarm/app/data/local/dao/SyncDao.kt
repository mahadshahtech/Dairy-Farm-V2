package com.dairyfarm.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.dairyfarm.app.data.local.entity.LocalSessionMetaEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.data.local.entity.SyncProbeEntity
import com.dairyfarm.app.data.local.entity.SyncStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncOutboxDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: SyncOutboxEntity)

    @Update
    suspend fun update(entity: SyncOutboxEntity)

    @Query(
        """
        SELECT * FROM sync_outbox
        WHERE status = 'PENDING'
          AND nextAttemptAtMillis <= :now
        ORDER BY
          CASE entityType
            WHEN 'customer' THEN 0
            WHEN 'expense_category' THEN 1
            WHEN 'inventory_category' THEN 2
            WHEN 'inventory_item' THEN 3
            WHEN 'care_activity' THEN 4
            WHEN 'milk_sale' THEN 5
            WHEN 'customer_payment' THEN 6
            WHEN 'expense' THEN 7
            WHEN 'inventory_movement' THEN 8
            WHEN 'sync_probe' THEN 9
            ELSE 99
          END ASC,
          createdAtMillis ASC
        LIMIT :limit
        """,
    )
    suspend fun dueOperations(now: Long, limit: Int): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_outbox WHERE status = 'NEEDS_ATTENTION' ORDER BY updatedAtMillis DESC")
    fun observeNeedsAttention(): Flow<List<SyncOutboxEntity>>

    @Query("SELECT * FROM sync_outbox WHERE status = 'NEEDS_ATTENTION' ORDER BY updatedAtMillis ASC")
    suspend fun listNeedsAttention(): List<SyncOutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status IN ('PENDING', 'IN_FLIGHT')")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'NEEDS_ATTENTION'")
    fun observeNeedsAttentionCount(): Flow<Int>

    @Query("SELECT * FROM sync_outbox WHERE operationId = :operationId LIMIT 1")
    suspend fun get(operationId: String): SyncOutboxEntity?

    @Query(
        """
        UPDATE sync_outbox SET status = 'PENDING', nextAttemptAtMillis = 0,
        updatedAtMillis = :now, lastErrorCode = NULL, lastErrorMessage = NULL
        WHERE status = 'NEEDS_ATTENTION'
        """,
    )
    suspend fun retryAllNeedsAttention(now: Long)

    /** Ops left IN_FLIGHT after a killed/offline push never become due otherwise. */
    @Query(
        """
        UPDATE sync_outbox SET status = 'PENDING', nextAttemptAtMillis = 0,
        updatedAtMillis = :now
        WHERE status = 'IN_FLIGHT'
        """,
    )
    suspend fun reclaimInFlight(now: Long)

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status != 'DONE'")
    suspend fun countUnresolved(): Int

    @Query(
        """
        SELECT COUNT(*) FROM sync_outbox
        WHERE status IN ('PENDING', 'IN_FLIGHT', 'NEEDS_ATTENTION')
        """,
    )
    suspend fun countPendingOrAttention(): Int

    @Query(
        """
        UPDATE sync_outbox SET entityId = :newEntityId, updatedAtMillis = :now
        WHERE entityType = :entityType AND entityId = :oldEntityId AND status != 'DONE'
        """,
    )
    suspend fun remapEntityId(entityType: String, oldEntityId: String, newEntityId: String, now: Long)
}

@Dao
interface SyncStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE farmId = :farmId LIMIT 1")
    suspend fun get(farmId: String): SyncStateEntity?

    @Query("SELECT * FROM sync_state WHERE farmId = :farmId LIMIT 1")
    fun observe(farmId: String): Flow<SyncStateEntity?>
}

@Dao
interface SyncProbeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SyncProbeEntity)

    @Query("SELECT * FROM sync_probes WHERE farmId = :farmId AND deleted = 0 ORDER BY updatedAtMillis DESC")
    fun observeActive(farmId: String): Flow<List<SyncProbeEntity>>

    @Query("SELECT * FROM sync_probes WHERE id = :id LIMIT 1")
    suspend fun get(id: String): SyncProbeEntity?
}

@Dao
interface LocalSessionMetaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: LocalSessionMetaEntity)

    @Query("SELECT * FROM local_session_meta WHERE id = 1 LIMIT 1")
    suspend fun get(): LocalSessionMetaEntity?
}
