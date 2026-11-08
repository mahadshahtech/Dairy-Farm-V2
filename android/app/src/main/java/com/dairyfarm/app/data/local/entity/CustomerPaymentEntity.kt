package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState

@Entity(
    tableName = "customer_payments",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "customerId"]),
        Index(value = ["milkSaleId"]),
        Index(value = ["syncState"]),
    ],
)
data class CustomerPaymentEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val customerId: String,
    val milkSaleId: String? = null,
    /** YYYY-MM-DD */
    val paidOn: String,
    val amount: String,
    /** CASH | BANK | OTHER */
    val method: String = "CASH",
    val notes: String? = null,
    val serverVersion: Long = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)
