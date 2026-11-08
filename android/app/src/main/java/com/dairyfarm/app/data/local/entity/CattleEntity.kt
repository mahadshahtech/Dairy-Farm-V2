package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.ReceiptUploadState

@Entity(
    tableName = "cattle",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "status"]),
        Index(value = ["farmId", "tag"]),
        Index(value = ["syncState"]),
    ],
)
data class CattleEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val tag: String,
    val name: String? = null,
    val animalType: String = "COW",
    val breed: String? = null,
    val dateOfBirth: String? = null,
    val estimatedAgeYears: String? = null,
    val acquisitionDate: String? = null,
    val acquisitionCost: String? = null,
    val gender: String = "FEMALE",
    val lactationStatus: String? = null,
    val productionStatus: String? = null,
    val weightKg: String? = null,
    val notes: String? = null,
    val identificationDetails: String? = null,
    /** ACTIVE | DRY | SOLD | DECEASED | ARCHIVED */
    val status: String = "ACTIVE",
    val photoLocalPath: String? = null,
    val photoRemoteKey: String? = null,
    val photoContentType: String? = null,
    val photoUploadState: ReceiptUploadState = ReceiptUploadState.NONE,
    val serverVersion: Long = 0,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "milk_productions",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "productionDate"]),
        Index(value = ["farmId", "cattleId"]),
        Index(value = ["farmId", "cattleId", "productionDate", "session"]),
        Index(value = ["syncState"]),
    ],
)
data class MilkProductionEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val cattleId: String,
    /** YYYY-MM-DD — farm calendar date; not rewritten on timezone change. */
    val productionDate: String,
    /** MORNING | AFTERNOON | EVENING */
    val session: String,
    val litres: String,
    val notes: String? = null,
    val serverVersion: Long = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val createdByUserId: String? = null,
    val updatedByUserId: String? = null,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)
