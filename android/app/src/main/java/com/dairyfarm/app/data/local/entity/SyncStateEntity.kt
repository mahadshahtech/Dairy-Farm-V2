package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val farmId: String,
    val pullCursor: Long = 0,
    val lastSuccessfulSyncAtMillis: Long? = null,
    val lastErrorMessage: String? = null,
    val isSyncing: Boolean = false,
)
