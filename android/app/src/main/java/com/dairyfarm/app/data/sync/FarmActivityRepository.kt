package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.domain.DisplayFormat
import com.dairyfarm.app.domain.FarmActivityDisplay
import com.dairyfarm.app.domain.FarmActivityDisplayStatus
import com.dairyfarm.app.domain.FarmActivityKind
import com.dairyfarm.app.domain.FarmActivityRow
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FarmDailySummaryLocal(
    val date: String,
    val feedLines: Int,
    val medicationLines: Int,
    val feedQtyNotes: List<String>,
    val medicationQtyNotes: List<String>,
    val totalCount: Int,
)

@Singleton
class FarmActivityRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val api: FarmActivityApi,
) {
    suspend fun loadLocalActivities(farmId: String): List<FarmActivityRow> = withContext(Dispatchers.IO) {
        val db = dbManager.dbForFarm(farmId)
        val cattle = db.cattleDao().listAll(farmId).associateBy { it.id }
        val items = db.inventoryItemDao().listAll(farmId).associateBy { it.id }
        val feedTypes = db.feedTypeDao().listAll(farmId).associateBy { it.id }
        val activities = db.careActivityDao().listAll(farmId)
        val lines = db.careActivityLineDao().listAllForFarm(farmId)
        val activityById = activities.associateBy { it.id }
        val out = ArrayList<FarmActivityRow>()

        for (line in lines) {
            val header = activityById[line.activityId] ?: continue
            val kind = if (header.activityType == "MEDICATION") {
                FarmActivityKind.CARE_MEDICATION
            } else {
                FarmActivityKind.CARE_FEED
            }
            val cow = cattle[line.cattleId]
            val item = items[line.itemId]
            val qtyLabel = DisplayFormat.volumeLitres(line.entryQty, line.entryUnit)
            out += FarmActivityRow(
                id = "care_line:${line.id}",
                kind = kind,
                sourceId = header.id,
                lineId = line.id,
                title = "${FarmActivityDisplay.kindLabel(kind)} · ${item?.name ?: "Item"}",
                summary = listOfNotNull(cow?.tag?.let { "Tag $it" }, qtyLabel, line.dosageNote).joinToString(" · "),
                cattleId = line.cattleId,
                cattleTag = cow?.tag,
                cattleName = cow?.name,
                itemId = line.itemId,
                itemName = item?.name,
                quantity = line.entryQty,
                unit = line.entryUnit,
                qtyBase = line.qtyBase,
                dosageNote = line.dosageNote,
                movementType = "CONSUMPTION",
                notes = header.notes,
                occurredAtIso = header.businessAtIso,
                occurredDate = header.businessDate,
                createdAtMillis = header.createdAtMillis,
                updatedAtMillis = header.updatedAtMillis,
                createdByUserId = header.createdByUserId,
                createdByName = null,
                status = FarmActivityDisplay.statusFromLocal(header.syncState, header.voided || line.voided),
            )
        }

        for (row in db.feedConsumptionDao().listInRange(farmId, "0000-01-01", "9999-12-31")) {
            if (row.deleted) continue
            val ft = feedTypes[row.feedTypeId]
            val cow = row.cattleId?.let { cattle[it] }
            out += FarmActivityRow(
                id = "legacy_feed:${row.id}",
                kind = FarmActivityKind.LEGACY_FEED,
                sourceId = row.id,
                title = "Feed (catalog) · ${ft?.name ?: "Feed"}",
                summary = listOfNotNull(
                    cow?.tag?.let { "Tag $it" } ?: row.groupLabel,
                    DisplayFormat.volumeLitres(row.quantity, ft?.unit ?: "kg"),
                ).joinToString(" · "),
                cattleId = row.cattleId,
                cattleTag = cow?.tag,
                cattleName = cow?.name,
                itemId = row.feedTypeId,
                itemName = ft?.name,
                quantity = row.quantity,
                unit = ft?.unit,
                notes = row.notes,
                occurredDate = row.consumedOn,
                createdAtMillis = row.createdAtMillis,
                updatedAtMillis = row.updatedAtMillis,
                status = FarmActivityDisplay.statusFromLocal(row.syncState, row.voided),
            )
        }

        for (row in db.healthEventDao().listAll(farmId)) {
            if (row.deleted) continue
            val cow = cattle[row.cattleId]
            out += FarmActivityRow(
                id = "health:${row.id}",
                kind = FarmActivityKind.HEALTH,
                sourceId = row.id,
                title = "Health · ${row.eventType}",
                summary = listOfNotNull(row.title, cow?.tag?.let { "Tag $it" }, row.medication, row.dosage)
                    .joinToString(" · "),
                cattleId = row.cattleId,
                cattleTag = cow?.tag,
                cattleName = cow?.name,
                itemName = row.medication,
                dosageNote = row.dosage,
                notes = row.notes,
                occurredDate = row.eventDate,
                createdAtMillis = row.createdAtMillis,
                updatedAtMillis = row.updatedAtMillis,
                status = FarmActivityDisplay.statusFromLocal(row.syncState, row.voided),
            )
        }

        for (row in db.breedingEventDao().listAll(farmId)) {
            if (row.deleted) continue
            val cow = cattle[row.cattleId]
            out += FarmActivityRow(
                id = "breeding:${row.id}",
                kind = FarmActivityKind.BREEDING,
                sourceId = row.id,
                title = "Breeding · ${row.eventType}",
                summary = listOfNotNull(cow?.tag?.let { "Tag $it" }, row.method, row.result).joinToString(" · "),
                cattleId = row.cattleId,
                cattleTag = cow?.tag,
                cattleName = cow?.name,
                notes = row.notes,
                occurredDate = row.eventDate,
                createdAtMillis = row.createdAtMillis,
                updatedAtMillis = row.updatedAtMillis,
                status = FarmActivityDisplay.statusFromLocal(row.syncState, row.voided),
            )
        }

        for (row in db.milkProductionDao().listInRange(farmId, "0000-01-01", "9999-12-31")) {
            if (row.deleted || row.voided) continue
            val cow = cattle[row.cattleId]
            out += FarmActivityRow(
                id = "milk:${row.id}",
                kind = FarmActivityKind.MILK_PRODUCTION,
                sourceId = row.id,
                title = "Milk · ${row.session}",
                summary = listOfNotNull(
                    cow?.tag?.let { "Tag $it" },
                    DisplayFormat.volumeLitres(row.litres),
                ).joinToString(" · "),
                cattleId = row.cattleId,
                cattleTag = cow?.tag,
                cattleName = cow?.name,
                quantity = row.litres,
                unit = "L",
                qtyBase = row.litres,
                notes = row.notes,
                occurredDate = row.productionDate,
                createdAtMillis = row.createdAtMillis,
                updatedAtMillis = row.updatedAtMillis,
                status = FarmActivityDisplay.statusFromLocal(row.syncState, row.voided),
            )
        }

        for (row in db.inventoryMovementDao().listActive(farmId)) {
            if (row.movementType == "CONSUMPTION") continue
            val item = items[row.itemId]
            out += FarmActivityRow(
                id = "inventory:${row.id}",
                kind = FarmActivityKind.INVENTORY,
                sourceId = row.id,
                title = "Stock · ${row.movementType}",
                summary = listOfNotNull(
                    item?.name,
                    DisplayFormat.volumeLitres(row.entryQty, row.entryUnit),
                ).joinToString(" · "),
                itemId = row.itemId,
                itemName = item?.name,
                quantity = row.entryQty,
                unit = row.entryUnit,
                qtyBase = row.qtyDeltaBase,
                movementType = row.movementType,
                notes = row.notes,
                occurredDate = row.businessDate,
                createdAtMillis = row.createdAtMillis,
                updatedAtMillis = row.updatedAtMillis,
                createdByUserId = row.createdByUserId,
                status = FarmActivityDisplay.statusFromLocal(row.syncState, row.voided),
            )
        }

        out.sortedWith(
            compareByDescending<FarmActivityRow> { it.occurredDate }
                .thenByDescending { it.occurredAtIso ?: "" }
                .thenByDescending { it.createdAtMillis },
        )
    }

    suspend fun refreshFromServer(
        farmId: String,
        fromDate: String?,
        toDate: String?,
        cattleId: String?,
    ): List<FarmActivityRow> = withContext(Dispatchers.IO) {
        val local = loadLocalActivities(farmId)
        val remote = runCatching {
            val body = if (cattleId != null) {
                api.cattleTimeline(
                    cattleId = cattleId,
                    fromDate = fromDate?.ifBlank { null },
                    toDate = toDate?.ifBlank { null },
                    includeVoided = "true",
                )
            } else {
                api.listActivities(
                    fromDate = fromDate?.ifBlank { null },
                    toDate = toDate?.ifBlank { null },
                    cattleId = null,
                    status = "ALL",
                    includeVoided = "true",
                    limit = 300,
                )
            }
            parseRemoteActivities(body)
        }.getOrDefault(emptyList())
        FarmActivityDisplay.mergeById(local, remote)
    }

    fun dailySummaryFromRows(date: String, rows: List<FarmActivityRow>): FarmDailySummaryLocal {
        val day = rows.filter {
            it.occurredDate == date && it.status != FarmActivityDisplayStatus.VOIDED
        }
        val feed = day.filter { it.kind == FarmActivityKind.CARE_FEED }
        val med = day.filter { it.kind == FarmActivityKind.CARE_MEDICATION }
        fun notes(list: List<FarmActivityRow>): List<String> =
            list.groupBy { it.itemName ?: "Item" }.map { (name, group) ->
                val qty = group.sumOf { it.qtyBase?.toDoubleOrNull() ?: 0.0 }
                "$name · ${DisplayFormat.volume(qty.toString())} base"
            }
        return FarmDailySummaryLocal(
            date = date,
            feedLines = feed.size,
            medicationLines = med.size,
            feedQtyNotes = notes(feed),
            medicationQtyNotes = notes(med),
            totalCount = day.size,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseRemoteActivities(body: Map<String, Any?>): List<FarmActivityRow> {
        val list = (body["activities"] as? List<*>).orEmpty()
        return list.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            fun str(key: String): String? = m[key]?.toString()?.takeIf { it != "null" }
            val kind = runCatching { FarmActivityKind.valueOf(str("kind") ?: return@mapNotNull null) }
                .getOrNull() ?: return@mapNotNull null
            val statusRaw = str("status")
            val status = when (statusRaw) {
                "VOIDED" -> FarmActivityDisplayStatus.VOIDED
                else -> FarmActivityDisplayStatus.SYNCED
            }
            val createdAt = str("createdAt")?.let {
                runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
            } ?: 0L
            val updatedAt = str("updatedAt")?.let {
                runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
            } ?: createdAt
            FarmActivityRow(
                id = str("id") ?: return@mapNotNull null,
                kind = kind,
                sourceId = str("sourceId") ?: "",
                lineId = str("lineId"),
                title = str("title") ?: kind.name,
                summary = str("summary") ?: "",
                cattleId = str("cattleId"),
                cattleTag = str("cattleTag"),
                cattleName = str("cattleName"),
                itemId = str("itemId"),
                itemName = str("itemName"),
                quantity = str("quantity"),
                unit = str("unit"),
                qtyBase = str("qtyBase"),
                dosageNote = str("dosageNote"),
                movementType = str("movementType"),
                notes = str("notes"),
                occurredAtIso = str("occurredAt"),
                occurredDate = str("occurredDate") ?: "",
                createdAtMillis = createdAt,
                updatedAtMillis = updatedAt,
                createdByUserId = str("createdByUserId"),
                createdByName = str("createdByName"),
                status = status,
            )
        }
    }
}
