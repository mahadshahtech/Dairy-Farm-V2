package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState

@Entity(
    tableName = "expense_categories",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "status"]),
        Index(value = ["syncState"]),
    ],
)
data class ExpenseCategoryEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val name: String,
    val sortOrder: Int = 0,
    val isSystemDefault: Boolean = false,
    /** ACTIVE | INACTIVE */
    val status: String = "ACTIVE",
    val serverVersion: Long = 0,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)
