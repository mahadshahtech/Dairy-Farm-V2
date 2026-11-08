package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.LocalSyncState

enum class FarmActivityKind {
    CARE_FEED,
    CARE_MEDICATION,
    LEGACY_FEED,
    HEALTH,
    BREEDING,
    MILK_PRODUCTION,
    INVENTORY,
}

enum class FarmActivityDisplayStatus {
    PENDING,
    SYNCED,
    NEEDS_ATTENTION,
    VOIDED,
}

data class FarmActivityRow(
    val id: String,
    val kind: FarmActivityKind,
    val sourceId: String,
    val lineId: String? = null,
    val title: String,
    val summary: String,
    val cattleId: String? = null,
    val cattleTag: String? = null,
    val cattleName: String? = null,
    val itemId: String? = null,
    val itemName: String? = null,
    val quantity: String? = null,
    val unit: String? = null,
    val qtyBase: String? = null,
    val dosageNote: String? = null,
    val movementType: String? = null,
    val notes: String? = null,
    val occurredAtIso: String? = null,
    val occurredDate: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val createdByUserId: String? = null,
    val createdByName: String? = null,
    val status: FarmActivityDisplayStatus,
)

object FarmActivityDisplay {
    fun kindLabel(kind: FarmActivityKind): String = when (kind) {
        FarmActivityKind.CARE_FEED -> "Feed"
        FarmActivityKind.CARE_MEDICATION -> "Medication"
        FarmActivityKind.LEGACY_FEED -> "Feed (catalog)"
        FarmActivityKind.HEALTH -> "Health"
        FarmActivityKind.BREEDING -> "Breeding"
        FarmActivityKind.MILK_PRODUCTION -> "Milk"
        FarmActivityKind.INVENTORY -> "Inventory"
    }

    fun statusLabel(status: FarmActivityDisplayStatus): String = when (status) {
        FarmActivityDisplayStatus.PENDING -> "Pending sync"
        FarmActivityDisplayStatus.SYNCED -> "Synchronized"
        FarmActivityDisplayStatus.NEEDS_ATTENTION -> "Needs attention"
        FarmActivityDisplayStatus.VOIDED -> "Voided"
    }

    fun statusFromLocal(syncState: LocalSyncState, voided: Boolean): FarmActivityDisplayStatus {
        if (voided) return FarmActivityDisplayStatus.VOIDED
        return when (syncState) {
            LocalSyncState.SAVED_OFFLINE, LocalSyncState.SYNCING -> FarmActivityDisplayStatus.PENDING
            LocalSyncState.SYNCED -> FarmActivityDisplayStatus.SYNCED
            LocalSyncState.NEEDS_ATTENTION -> FarmActivityDisplayStatus.NEEDS_ATTENTION
        }
    }

    fun mergeById(local: List<FarmActivityRow>, remote: List<FarmActivityRow>): List<FarmActivityRow> {
        val map = LinkedHashMap<String, FarmActivityRow>()
        for (row in local) map[row.id] = row
        for (row in remote) {
            val existing = map[row.id]
            if (existing == null) {
                map[row.id] = row
            } else if (existing.status == FarmActivityDisplayStatus.PENDING ||
                existing.status == FarmActivityDisplayStatus.NEEDS_ATTENTION
            ) {
                // Keep local sync status for pending/failed offline rows.
                map[row.id] = row.copy(
                    status = existing.status,
                    createdByName = row.createdByName ?: existing.createdByName,
                )
            } else {
                map[row.id] = row.copy(
                    status = if (row.status == FarmActivityDisplayStatus.VOIDED) {
                        FarmActivityDisplayStatus.VOIDED
                    } else {
                        existing.status
                    },
                    createdByName = row.createdByName ?: existing.createdByName,
                )
            }
        }
        return map.values.sortedWith(
            compareByDescending<FarmActivityRow> { it.occurredDate }
                .thenByDescending { it.occurredAtIso ?: "" }
                .thenByDescending { it.createdAtMillis },
        )
    }

    fun filterRows(
        rows: List<FarmActivityRow>,
        query: String,
        kind: FarmActivityKind?,
        status: FarmActivityDisplayStatus?,
        cattleId: String?,
        fromDate: String,
        toDate: String,
        employeeUserId: String?,
    ): List<FarmActivityRow> {
        val q = query.trim().lowercase()
        return rows.filter { row ->
            if (cattleId != null && row.cattleId != cattleId) return@filter false
            if (kind != null && row.kind != kind) return@filter false
            if (status != null && row.status != status) return@filter false
            if (employeeUserId != null && row.createdByUserId != employeeUserId) return@filter false
            if (fromDate.isNotBlank() && row.occurredDate < fromDate) return@filter false
            if (toDate.isNotBlank() && row.occurredDate > toDate) return@filter false
            if (q.isEmpty()) return@filter true
            listOfNotNull(
                row.title,
                row.summary,
                row.cattleTag,
                row.itemName,
                row.createdByName,
            ).any { it.lowercase().contains(q) }
        }
    }
}
