package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.OutboxStatus

@Entity(
    tableName = "sync_outbox",
    indices = [
        Index(value = ["status", "createdAtMillis"]),
        Index(value = ["entityType", "entityId"]),
    ],
)
data class SyncOutboxEntity(
    @PrimaryKey val operationId: String,
    val farmId: String,
    val entityType: String,
    val entityId: String,
    /** upsert | delete */
    val op: String,
    val payloadJson: String?,
    val expectedVersion: Long?,
    val status: OutboxStatus = OutboxStatus.PENDING,
    val attemptCount: Int = 0,
    val lastErrorCode: String? = null,
    val lastErrorMessage: String? = null,
    val serverVersion: Long? = null,
    val serverRecordJson: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val nextAttemptAtMillis: Long = 0,
)
