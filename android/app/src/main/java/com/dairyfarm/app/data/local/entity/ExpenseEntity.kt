package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.ReceiptUploadState

@Entity(
    tableName = "expenses",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "expenseDate"]),
        Index(value = ["farmId", "categoryId"]),
        Index(value = ["syncState"]),
        Index(value = ["receiptUploadState"]),
    ],
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val categoryId: String,
    /** YYYY-MM-DD */
    val expenseDate: String,
    val description: String,
    val quantity: String,
    val unit: String,
    val rate: String,
    val amount: String,
    val notes: String? = null,
    val receiptLocalPath: String? = null,
    val receiptRemoteKey: String? = null,
    val receiptContentType: String? = null,
    val receiptUploadState: ReceiptUploadState = ReceiptUploadState.NONE,
    val serverVersion: Long = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val createdByUserId: String? = null,
    val updatedByUserId: String? = null,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)
