package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.entity.BreedingEventEntity
import com.dairyfarm.app.data.local.entity.FeedConsumptionEntity
import com.dairyfarm.app.data.local.entity.FeedTypeEntity
import com.dairyfarm.app.data.local.entity.HealthEventEntity
import com.dairyfarm.app.data.local.entity.LocalAlertStateEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.AlertCalculator
import com.dairyfarm.app.domain.AlertPrefs
import com.dairyfarm.app.domain.BreedingDates
import com.dairyfarm.app.domain.LocalAlert
import com.dairyfarm.app.domain.Money
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import androidx.room.withTransaction
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Query

interface CareApi {
    @GET("v1/alerts")
    suspend fun alerts(@Query("includeDismissed") includeDismissed: Boolean = false): Map<String, Any?>

    @POST("v1/alerts/status")
    suspend fun setAlertStatus(@Body body: Map<String, String>): Map<String, Any?>

    @GET("v1/alerts/preferences")
    suspend fun preferences(): Map<String, Any?>

    @PATCH("v1/alerts/preferences")
    suspend fun patchPreferences(@Body body: Map<String, Any?>): Map<String, Any?>
}

@Singleton
class CareRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    private val careApi: CareApi,
    moshi: Moshi,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    suspend fun observeFeedTypes(farmId: String): Flow<List<FeedTypeEntity>> =
        dbManager.dbForFarm(farmId).feedTypeDao().observe(farmId)

    suspend fun observeFeedConsumptions(farmId: String): Flow<List<FeedConsumptionEntity>> =
        dbManager.dbForFarm(farmId).feedConsumptionDao().observe(farmId)

    suspend fun observeHealth(farmId: String, cattleId: String?): Flow<List<HealthEventEntity>> =
        dbManager.dbForFarm(farmId).healthEventDao().observe(farmId, cattleId)

    suspend fun observeBreeding(farmId: String, cattleId: String?): Flow<List<BreedingEventEntity>> =
        dbManager.dbForFarm(farmId).breedingEventDao().observe(farmId, cattleId)

    suspend fun saveFeedType(
        farmId: String,
        id: String? = null,
        name: String,
        category: String,
        unit: String,
        unitCost: String?,
        notes: String?,
    ): FeedTypeEntity {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        val entityId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) db.feedTypeDao().get(id) else null
        val entity = FeedTypeEntity(
            id = entityId,
            farmId = farmId,
            name = name.trim(),
            category = category.ifBlank { "GENERAL" },
            unit = unit.ifBlank { "kg" },
            unitCost = unitCost?.takeIf { it.isNotBlank() }?.let { Money.money2(Money.parse(it)) },
            notes = notes?.trim()?.ifBlank { null },
            status = "ACTIVE",
            serverVersion = existing?.serverVersion ?: 0,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        enqueue(farmId, SyncEntities.FEED_TYPE, entityId, "upsert", mapOf(
            "name" to entity.name,
            "category" to entity.category,
            "unit" to entity.unit,
            "unitCost" to entity.unitCost,
            "notes" to entity.notes,
            "status" to entity.status,
        ), if (existing == null) 0 else existing.serverVersion) {
            db.feedTypeDao().upsert(entity)
        }
        return entity
    }

    suspend fun saveFeedConsumption(
        farmId: String,
        feedTypeId: String,
        cattleId: String?,
        groupLabel: String?,
        consumedOn: String,
        quantity: String,
        notes: String?,
    ): FeedConsumptionEntity {
        val db = dbManager.dbForFarm(farmId)
        val ft = db.feedTypeDao().get(feedTypeId)
        val qty = Money.volume3(Money.parseVolume(quantity))
        val cost = ft?.unitCost?.let {
            Money.money2(Money.parse(it).multiply(Money.parseVolume(qty)))
        }
        val now = System.currentTimeMillis()
        val entityId = UUID.randomUUID().toString()
        val entity = FeedConsumptionEntity(
            id = entityId,
            farmId = farmId,
            feedTypeId = feedTypeId,
            cattleId = cattleId,
            groupLabel = groupLabel?.trim()?.ifBlank { null },
            consumedOn = consumedOn,
            quantity = qty,
            estimatedCost = cost,
            notes = notes?.trim()?.ifBlank { null },
            serverVersion = 0,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = now,
        )
        enqueue(farmId, SyncEntities.FEED_CONSUMPTION, entityId, "upsert", mapOf(
            "feedTypeId" to feedTypeId,
            "cattleId" to cattleId,
            "groupLabel" to entity.groupLabel,
            "consumedOn" to consumedOn,
            "quantity" to qty,
            "estimatedCost" to cost,
            "notes" to entity.notes,
        ), 0) {
            db.feedConsumptionDao().upsert(entity)
        }
        return entity
    }

    suspend fun saveHealthEvent(
        farmId: String,
        cattleId: String,
        eventType: String,
        eventDate: String,
        title: String,
        diagnosis: String?,
        medication: String?,
        notes: String?,
        treatmentCost: String?,
        linkedExpenseId: String?,
        followUpDate: String?,
        nextDueDate: String?,
    ): HealthEventEntity {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        val entityId = UUID.randomUUID().toString()
        val entity = HealthEventEntity(
            id = entityId,
            farmId = farmId,
            cattleId = cattleId,
            eventType = eventType.uppercase(),
            eventDate = eventDate,
            title = title.trim(),
            diagnosis = diagnosis?.trim()?.ifBlank { null },
            medication = medication?.trim()?.ifBlank { null },
            notes = notes?.trim()?.ifBlank { null },
            treatmentCost = treatmentCost?.takeIf { it.isNotBlank() }?.let {
                Money.money2(Money.parse(it))
            },
            linkedExpenseId = linkedExpenseId,
            followUpDate = followUpDate?.ifBlank { null },
            nextDueDate = nextDueDate?.ifBlank { null },
            serverVersion = 0,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = now,
        )
        enqueue(farmId, SyncEntities.HEALTH_EVENT, entityId, "upsert", mapOf(
            "cattleId" to cattleId,
            "eventType" to entity.eventType,
            "eventDate" to eventDate,
            "title" to entity.title,
            "diagnosis" to entity.diagnosis,
            "medication" to entity.medication,
            "notes" to entity.notes,
            "treatmentCost" to entity.treatmentCost,
            "linkedExpenseId" to linkedExpenseId,
            "followUpDate" to entity.followUpDate,
            "nextDueDate" to entity.nextDueDate,
        ), 0) {
            db.healthEventDao().upsert(entity)
        }
        return entity
    }

    suspend fun saveBreedingEvent(
        farmId: String,
        cattleId: String,
        eventType: String,
        eventDate: String,
        method: String?,
        result: String?,
        notes: String?,
        calfTag: String?,
        gestationDays: Int = BreedingDates.DEFAULT_GESTATION_DAYS,
        pregnancyCheckDays: Int = BreedingDates.DEFAULT_PREGNANCY_CHECK_DAYS,
    ): BreedingEventEntity {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        val entityId = UUID.randomUUID().toString()
        val type = eventType.uppercase()
        val expected = if (type == "INSEMINATION" || type == "MATING") {
            BreedingDates.expectedCalving(eventDate, gestationDays)
        } else {
            null
        }
        val pregDue = if (type == "INSEMINATION" || type == "MATING") {
            BreedingDates.pregnancyCheckDue(eventDate, pregnancyCheckDays)
        } else {
            null
        }
        val entity = BreedingEventEntity(
            id = entityId,
            farmId = farmId,
            cattleId = cattleId,
            eventType = type,
            eventDate = eventDate,
            method = method?.trim()?.ifBlank { null },
            result = result?.trim()?.ifBlank { null },
            expectedCalvingDate = expected,
            pregnancyCheckDueDate = pregDue,
            calfTag = calfTag?.trim()?.ifBlank { null },
            notes = notes?.trim()?.ifBlank { null },
            serverVersion = 0,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = now,
        )
        enqueue(farmId, SyncEntities.BREEDING_EVENT, entityId, "upsert", mapOf(
            "cattleId" to cattleId,
            "eventType" to type,
            "eventDate" to eventDate,
            "method" to entity.method,
            "result" to entity.result,
            "expectedCalvingDate" to expected,
            "pregnancyCheckDueDate" to pregDue,
            "calfTag" to entity.calfTag,
            "notes" to entity.notes,
        ), 0) {
            db.breedingEventDao().upsert(entity)
        }
        return entity
    }

    private val prefsCache = mutableMapOf<String, AlertPrefs>()

    fun cachedAlertPrefs(farmId: String): AlertPrefs = prefsCache[farmId] ?: AlertPrefs()

    suspend fun loadAlertPrefs(farmId: String): AlertPrefs {
        val remote = runCatching { careApi.preferences() }.getOrNull()
        val prefs = parsePrefs(remote) ?: prefsCache[farmId] ?: AlertPrefs()
        prefsCache[farmId] = prefs
        return prefs
    }

    suspend fun saveAlertPrefs(
        farmId: String,
        gestationDays: Int,
        pregnancyCheckDays: Int,
        heatCycleDays: Int,
        vaccinationLeadDays: Int,
        calvingLeadDays: Int,
        productionDropPercent: Int,
        alertsEnabled: Boolean,
    ): AlertPrefs {
        val threshold = Money.parse((productionDropPercent.coerceIn(1, 90) / 100.0).toString())
        val body = mapOf(
            "gestationDays" to gestationDays,
            "pregnancyCheckDaysAfterBreeding" to pregnancyCheckDays,
            "heatCycleDays" to heatCycleDays,
            "vaccinationLeadDays" to vaccinationLeadDays,
            "calvingLeadDays" to calvingLeadDays,
            "productionDropThreshold" to Money.money2(threshold),
            "alertsEnabled" to alertsEnabled,
        )
        val remote = runCatching { careApi.patchPreferences(body) }.getOrNull()
        val prefs = parsePrefs(remote) ?: AlertPrefs(
            gestationDays = gestationDays,
            pregnancyCheckDays = pregnancyCheckDays,
            heatCycleDays = heatCycleDays,
            vaccinationLeadDays = vaccinationLeadDays,
            calvingLeadDays = calvingLeadDays,
            productionDropThreshold = threshold,
            alertsEnabled = alertsEnabled,
        )
        prefsCache[farmId] = prefs
        return prefs
    }

    suspend fun localAlerts(farmId: String): List<LocalAlert> {
        val db = dbManager.dbForFarm(farmId)
        val today = LocalDate.now().toString()
        val prefs = prefsCache[farmId] ?: loadAlertPrefs(farmId)
        return AlertCalculator.compute(
            today = today,
            cattle = db.cattleDao().listAll(farmId),
            health = db.healthEventDao().listAll(farmId),
            breeding = db.breedingEventDao().listAll(farmId),
            productions = db.milkProductionDao().listInRange(
                farmId,
                BreedingDates.addDays(today, -14),
                today,
            ),
            states = db.localAlertStateDao().listForFarm(farmId),
            prefs = prefs,
        )
    }

    suspend fun setLocalAlertStatus(farmId: String, alertKey: String, status: String) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.localAlertStateDao().get(farmId, alertKey)
        db.localAlertStateDao().upsert(
            LocalAlertStateEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                farmId = farmId,
                alertKey = alertKey,
                status = status,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
        runCatching {
            careApi.setAlertStatus(mapOf("alertKey" to alertKey, "status" to status))
        }
    }

    suspend fun fetchRemoteAlerts(): Map<String, Any?>? =
        runCatching { careApi.alerts(false) }.getOrNull()

    private fun parsePrefs(raw: Map<String, Any?>?): AlertPrefs? {
        if (raw == null) return null
        @Suppress("UNCHECKED_CAST")
        val src = (raw["preferences"] as? Map<String, Any?>) ?: raw
        fun num(key: String, default: Int): Int =
            (src[key] as? Number)?.toInt() ?: default
        val drop = when (val v = src["productionDropThreshold"]) {
            is Number -> Money.parse(v.toString())
            is String -> Money.parse(v)
            else -> java.math.BigDecimal("0.30")
        }
        return AlertPrefs(
            gestationDays = num("gestationDays", BreedingDates.DEFAULT_GESTATION_DAYS),
            pregnancyCheckDays = num(
                "pregnancyCheckDaysAfterBreeding",
                BreedingDates.DEFAULT_PREGNANCY_CHECK_DAYS,
            ),
            heatCycleDays = num("heatCycleDays", BreedingDates.DEFAULT_HEAT_CYCLE_DAYS),
            vaccinationLeadDays = num("vaccinationLeadDays", 7),
            followUpLeadDays = num("followUpLeadDays", 3),
            calvingLeadDays = num("calvingLeadDays", 14),
            missingProductionLookbackDays = num("missingProductionLookbackDays", 2),
            productionDropThreshold = drop,
            alertsEnabled = src["alertsEnabled"] as? Boolean ?: true,
        )
    }

    private suspend fun enqueue(
        farmId: String,
        entityType: String,
        entityId: String,
        op: String,
        payload: Map<String, Any?>,
        expectedVersion: Long,
        persist: suspend () -> Unit,
    ) {
        val now = System.currentTimeMillis()
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = entityType,
            entityId = entityId,
            op = op,
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        val db = dbManager.dbForFarm(farmId)
        db.withTransaction {
            persist()
            db.syncOutboxDao().insert(outbox)
        }
        syncScheduler.enqueueImmediateSync()
    }
}
