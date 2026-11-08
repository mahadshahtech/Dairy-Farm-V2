package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState

/**
 * Local mirror of infrastructure sync_probe records.
 * Not a production dairy business module.
 */
@Entity(
    tableName = "sync_probes",
    indices = [Index(value = ["farmId"]), Index(value = ["syncState"])],
)
data class SyncProbeEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val title: String,
    val body: String,
    val serverVersion: Long = 0,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)
