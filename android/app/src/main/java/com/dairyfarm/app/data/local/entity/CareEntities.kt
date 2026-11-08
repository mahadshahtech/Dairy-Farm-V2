package com.dairyfarm.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dairyfarm.app.data.local.LocalSyncState

@Entity(
    tableName = "feed_types",
    indices = [Index(value = ["farmId"]), Index(value = ["syncState"])],
)
data class FeedTypeEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val name: String,
    val category: String = "GENERAL",
    val unit: String = "kg",
    val unitCost: String? = null,
    val notes: String? = null,
    val status: String = "ACTIVE",
    val serverVersion: Long = 0,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "feed_consumptions",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "consumedOn"]),
        Index(value = ["farmId", "cattleId"]),
        Index(value = ["syncState"]),
    ],
)
data class FeedConsumptionEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val feedTypeId: String,
    val cattleId: String? = null,
    val groupLabel: String? = null,
    val consumedOn: String,
    val quantity: String,
    val estimatedCost: String? = null,
    val notes: String? = null,
    val serverVersion: Long = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "health_events",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "cattleId"]),
        Index(value = ["farmId", "eventDate"]),
        Index(value = ["syncState"]),
    ],
)
data class HealthEventEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val cattleId: String,
    val eventType: String,
    val eventDate: String,
    val title: String,
    val diagnosis: String? = null,
    val medication: String? = null,
    val dosage: String? = null,
    val veterinarian: String? = null,
    val notes: String? = null,
    val treatmentCost: String? = null,
    val linkedExpenseId: String? = null,
    val followUpDate: String? = null,
    val nextDueDate: String? = null,
    val serverVersion: Long = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "breeding_events",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "cattleId"]),
        Index(value = ["farmId", "eventDate"]),
        Index(value = ["syncState"]),
    ],
)
data class BreedingEventEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val cattleId: String,
    val eventType: String,
    val eventDate: String,
    val method: String? = null,
    val sireOrSemenId: String? = null,
    val result: String? = null,
    val expectedCalvingDate: String? = null,
    val pregnancyCheckDueDate: String? = null,
    val calfTag: String? = null,
    val calfGender: String? = null,
    val notes: String? = null,
    val serverVersion: Long = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val updatedAtMillis: Long,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "care_activities",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["farmId", "businessDate"]),
        Index(value = ["syncState"]),
    ],
)
data class CareActivityEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    /** FEED | MEDICATION */
    val activityType: String,
    val businessDate: String,
    val businessAtIso: String? = null,
    val notes: String? = null,
    val serverVersion: Long = 0,
    val syncState: LocalSyncState = LocalSyncState.SAVED_OFFLINE,
    val voided: Boolean = false,
    val deleted: Boolean = false,
    val createdByUserId: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

@Entity(
    tableName = "care_activity_lines",
    indices = [
        Index(value = ["farmId"]),
        Index(value = ["activityId"]),
        Index(value = ["farmId", "cattleId"]),
        Index(value = ["itemId"]),
    ],
)
data class CareActivityLineEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val activityId: String,
    val cattleId: String,
    val itemId: String,
    val entryQty: String,
    val entryUnit: String,
    val qtyBase: String,
    val dosageNote: String? = null,
    val sortOrder: Int = 0,
    val voided: Boolean = false,
    val deleted: Boolean = false,
)

@Entity(
    tableName = "local_alert_states",
    indices = [Index(value = ["farmId", "alertKey"], unique = true)],
)
data class LocalAlertStateEntity(
    @PrimaryKey val id: String,
    val farmId: String,
    val alertKey: String,
    /** UNREAD | READ | DISMISSED */
    val status: String = "UNREAD",
    val updatedAtMillis: Long,
)
