package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState

@Entity(
    tableName = "milk_sales",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "saleDate"]),
        Index(value = ["farmId", "customerId"]),
        Index(value = ["syncState"]),
    ],
)
data class MilkSaleEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val customerId: String,
    /** YYYY-MM-DD */
    val saleDate: String,
    val litres: String,
    val rate: String,
    val amount: String,
    /** CASH | CREDIT */
    val saleType: String,
    val notes: String? = null,
    /** Set when CASH sale creates linked payment locally */
    val linkedPaymentId: String? = null,
    val serverVersion: Long = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)
