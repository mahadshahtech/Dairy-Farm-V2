package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState

@Entity(
    tableName = "customers",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "status"]),
        Index(value = ["farmId", "name"]),
        Index(value = ["syncState"]),
    ],
)
data class CustomerEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val name: String,
    val phone: String? = null,
    val address: String? = null,
    val notes: String? = null,
    /** ACTIVE | INACTIVE */
    val status: String = "ACTIVE",
    /** Decimal string; null → use farm default */
    val defaultMilkRate: String? = null,
    val serverVersion: Long = 0,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)
