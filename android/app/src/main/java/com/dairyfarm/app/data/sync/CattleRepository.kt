package com.dairyfarm.app.data.sync

import android.content.Context
import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.ReceiptUploadState
import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.Money
import com.dairyfarm.app.data.sync.SyncScheduler
import com.squareup.moshi.Moshi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

class DuplicateCattleTagException(tag: String) :
    IllegalStateException("Active cattle with tag \"$tag\" already exists on this farm")

class DuplicateProductionSessionException :
    IllegalStateException(
        "A production entry already exists for this animal, date, and session — not auto-merged",
    )

class InactiveCattleProductionException(status: String) :
    IllegalStateException("Cannot record production for ${status.lowercase()} cattle")

@Singleton
class CattleRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    private val cattleApi: CattleApi,
    moshi: Moshi,
    @ApplicationContext private val context: Context,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        com.squareup.moshi.Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Any::class.java,
        ),
    )

    suspend fun observeCattle(farmId: String, includeArchived: Boolean = false): Flow<List<CattleEntity>> =
        dbManager.dbForFarm(farmId).cattleDao().observe(farmId, includeArchived)

    suspend fun getCattle(farmId: String, id: String): CattleEntity? =
        dbManager.dbForFarm(farmId).cattleDao().get(id)?.takeIf { it.farmId == farmId }

    suspend fun listCattle(farmId: String): List<CattleEntity> =
        dbManager.dbForFarm(farmId).cattleDao().listAll(farmId)

    suspend fun observeProduction(farmId: String, cattleId: String): Flow<List<MilkProductionEntity>> =
        dbManager.dbForFarm(farmId).milkProductionDao().observeForCattle(farmId, cattleId)

    suspend fun listProductionInRange(
        farmId: String,
        fromDate: String,
        toDate: String,
    ): List<MilkProductionEntity> =
        dbManager.dbForFarm(farmId).milkProductionDao().listInRange(farmId, fromDate, toDate)

    suspend fun saveCattleOffline(
        farmId: String,
        id: String? = null,
        tag: String,
        name: String?,
        animalType: String,
        breed: String?,
        dateOfBirth: String?,
        estimatedAgeYears: String?,
        acquisitionDate: String?,
        acquisitionCost: String?,
        gender: String,
        lactationStatus: String?,
        productionStatus: String?,
        weightKg: String?,
        notes: String?,
        identificationDetails: String?,
        status: String,
        photoSourcePath: String? = null,
        expectedVersion: Long = 0,
    ): CattleEntity {
        require(tag.isNotBlank()) { "Tag is required" }
        val cattleId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) getCattle(farmId, id) else null
        val conflict = dbManager.dbForFarm(farmId).cattleDao()
            .findActiveTagConflict(farmId, tag.trim(), cattleId)
        if (conflict != null && status in listOf("ACTIVE", "DRY")) {
            throw DuplicateCattleTagException(tag.trim())
        }

        val now = System.currentTimeMillis()
        var photoLocal = existing?.photoLocalPath
        var photoUpload = existing?.photoUploadState ?: ReceiptUploadState.NONE
        if (photoSourcePath != null) {
            photoLocal = copyPhoto(farmId, cattleId, photoSourcePath)
            photoUpload = ReceiptUploadState.PENDING
        }

        val entity = CattleEntity(
            id = cattleId,
            farmId = farmId,
            tag = tag.trim(),
            name = name?.trim()?.ifBlank { null },
            animalType = animalType.ifBlank { "COW" },
            breed = breed?.trim()?.ifBlank { null },
            dateOfBirth = dateOfBirth?.ifBlank { null },
            estimatedAgeYears = estimatedAgeYears?.ifBlank { null },
            acquisitionDate = acquisitionDate?.ifBlank { null },
            acquisitionCost = acquisitionCost?.takeIf { it.isNotBlank() }?.let {
                Money.money2(Money.parse(it))
            },
            gender = gender.ifBlank { "FEMALE" },
            lactationStatus = lactationStatus?.trim()?.ifBlank { null },
            productionStatus = productionStatus?.trim()?.ifBlank { null },
            weightKg = weightKg?.ifBlank { null },
            notes = notes?.trim()?.ifBlank { null },
            identificationDetails = identificationDetails?.trim()?.ifBlank { null },
            status = status,
            photoLocalPath = photoLocal,
            photoRemoteKey = existing?.photoRemoteKey,
            photoContentType = existing?.photoContentType,
            photoUploadState = photoUpload,
            serverVersion = existing?.serverVersion ?: 0,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        val payload = mapOf(
            "tag" to entity.tag,
            "name" to entity.name,
            "animalType" to entity.animalType,
            "breed" to entity.breed,
            "dateOfBirth" to entity.dateOfBirth,
            "estimatedAgeYears" to entity.estimatedAgeYears,
            "acquisitionDate" to entity.acquisitionDate,
            "acquisitionCost" to entity.acquisitionCost,
            "gender" to entity.gender,
            "lactationStatus" to entity.lactationStatus,
            "productionStatus" to entity.productionStatus,
            "weightKg" to entity.weightKg,
            "notes" to entity.notes,
            "identificationDetails" to entity.identificationDetails,
            "status" to entity.status,
            "photoObjectKey" to entity.photoRemoteKey,
            "photoContentType" to entity.photoContentType,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.CATTLE,
            entityId = cattleId,
            op = "upsert",
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = if (existing == null) 0 else expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveCattleAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
        return entity
    }

    suspend fun archiveCattleOffline(farmId: String, cattleId: String) {
        val existing = getCattle(farmId, cattleId) ?: return
        val now = System.currentTimeMillis()
        val archived = existing.copy(
            status = "ARCHIVED",
            deleted = true,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.CATTLE,
            entityId = cattleId,
            op = "delete",
            payloadJson = null,
            expectedVersion = existing.serverVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveCattleAndOutbox(farmId, archived, outbox)
        syncScheduler.enqueueImmediateSync()
    }

    suspend fun saveProductionOffline(
        farmId: String,
        userId: String?,
        id: String? = null,
        cattleId: String,
        productionDate: String,
        session: String,
        litres: String,
        notes: String?,
        expectedVersion: Long = 0,
    ): MilkProductionEntity {
        val animal = getCattle(farmId, cattleId)
            ?: throw IllegalArgumentException("Cattle not found")
        val productionId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) {
            dbManager.dbForFarm(farmId).milkProductionDao().get(id)
        } else {
            null
        }
        if (existing == null && animal.status in listOf("SOLD", "DECEASED", "ARCHIVED")) {
            throw InactiveCattleProductionException(animal.status)
        }
        val litresBd = Money.parseVolume(litres)
        require(litresBd > BigDecimal.ZERO) { "Litres must be positive" }
        require(litresBd <= BigDecimal("100")) { "Litres must be ≤ 100 per session" }
        val sess = session.uppercase()
        require(sess in listOf("MORNING", "AFTERNOON", "EVENING")) { "Invalid session" }

        val conflict = dbManager.dbForFarm(farmId).milkProductionDao().findSessionConflict(
            farmId, cattleId, productionDate, sess, productionId,
        )
        if (conflict != null) throw DuplicateProductionSessionException()

        val now = System.currentTimeMillis()
        val entity = MilkProductionEntity(
            id = productionId,
            farmId = farmId,
            cattleId = cattleId,
            productionDate = productionDate,
            session = sess,
            litres = Money.volume3(litresBd),
            notes = notes?.trim()?.ifBlank { null },
            serverVersion = existing?.serverVersion ?: 0,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            createdByUserId = existing?.createdByUserId ?: userId,
            updatedByUserId = userId,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.MILK_PRODUCTION,
            entityId = productionId,
            op = "upsert",
            payloadJson = mapAdapter.toJson(
                mapOf(
                    "cattleId" to cattleId,
                    "productionDate" to productionDate,
                    "session" to sess,
                    "litres" to entity.litres,
                    "notes" to entity.notes,
                ),
            ),
            expectedVersion = if (existing == null) 0 else expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveProductionAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
        return entity
    }

    suspend fun voidProductionOffline(farmId: String, productionId: String) {
        val db = dbManager.dbForFarm(farmId)
        val existing = db.milkProductionDao().get(productionId) ?: return
        require(existing.farmId == farmId)
        val now = System.currentTimeMillis()
        val voided = existing.copy(
            voided = true,
            deleted = true,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.MILK_PRODUCTION,
            entityId = productionId,
            op = "delete",
            payloadJson = null,
            expectedVersion = existing.serverVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveProductionAndOutbox(farmId, voided, outbox)
        syncScheduler.enqueueImmediateSync()
    }

    /**
     * Download protected cattle photos into farm-scoped private cache.
     * Invalidates stale local files when photoRemoteKey changes.
     */
    suspend fun downloadMissingPhotos(farmId: String, limit: Int = 10) {
        val db = dbManager.dbForFarm(farmId)
        val animals = db.cattleDao().listAll(farmId)
            .filter { !it.deleted && !it.photoRemoteKey.isNullOrBlank() }
            .filter { animal ->
                val path = animal.photoLocalPath
                path == null || !File(path).exists() || !path.contains("/cattle_photos/$farmId/")
            }
            .take(limit)
        for (animal in animals) {
            downloadAndCachePhoto(farmId, animal.id)
        }
    }

    suspend fun downloadAndCachePhoto(farmId: String, cattleId: String): CattleEntity? {
        val db = dbManager.dbForFarm(farmId)
        val animal = db.cattleDao().get(cattleId)?.takeIf { it.farmId == farmId } ?: return null
        val remoteKey = animal.photoRemoteKey ?: return animal
        // Cross-farm path guard: cache only under this farm's directory.
        val dir = File(context.filesDir, "cattle_photos/$farmId").apply { mkdirs() }
        val ext = when {
            animal.photoContentType?.contains("png") == true -> "png"
            animal.photoContentType?.contains("webp") == true -> "webp"
            else -> "jpg"
        }
        val dest = File(dir, "$cattleId.$ext")
        // Invalidate if remote key encoded in sibling marker differs
        val marker = File(dir, "$cattleId.key")
        if (dest.exists() && marker.exists() && marker.readText() == remoteKey) {
            if (animal.photoLocalPath != dest.absolutePath) {
                val updated = animal.copy(photoLocalPath = dest.absolutePath)
                db.cattleDao().upsert(updated)
                return updated
            }
            return animal
        }
        return try {
            val response = cattleApi.downloadPhoto(cattleId)
            if (!response.isSuccessful) {
                if (response.code() == 404) {
                    dest.delete()
                    marker.delete()
                    val cleared = animal.copy(photoLocalPath = null, photoRemoteKey = null)
                    db.cattleDao().upsert(cleared)
                    return cleared
                }
                return animal
            }
            val body = response.body() ?: return animal
            body.byteStream().use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            val contentType = response.headers()["Content-Type"] ?: animal.photoContentType
            marker.writeText(remoteKey)
            val updated = animal.copy(
                photoLocalPath = dest.absolutePath,
                photoContentType = contentType,
                photoUploadState = ReceiptUploadState.UPLOADED,
                updatedAtMillis = System.currentTimeMillis(),
            )
            db.cattleDao().upsert(updated)
            updated
        } catch (_: Exception) {
            animal
        }
    }

    /**
     * Upload only after cattle row is on the server (serverVersion > 0).
     * Missing files → FAILED; never marks UPLOADED without server confirmation.
     */
    suspend fun uploadPendingPhotos(farmId: String) {
        val db = dbManager.dbForFarm(farmId)
        val pending = db.cattleDao().pendingPhotoUploads(farmId, limit = 10)
        for (animal in pending) {
            val path = animal.photoLocalPath ?: continue
            val file = File(path)
            if (!file.exists()) {
                db.cattleDao().upsert(animal.copy(photoUploadState = ReceiptUploadState.FAILED))
                continue
            }
            if (animal.serverVersion <= 0) continue
            db.cattleDao().upsert(animal.copy(photoUploadState = ReceiptUploadState.UPLOADING))
            try {
                val bytes = file.readBytes()
                val contentType = animal.photoContentType ?: "image/jpeg"
                val response = cattleApi.uploadPhoto(
                    animal.id,
                    CattlePhotoUploadRequest(
                        contentType = contentType,
                        dataBase64 = android.util.Base64.encodeToString(
                            bytes,
                            android.util.Base64.NO_WRAP,
                        ),
                        expectedVersion = animal.serverVersion,
                    ),
                )
                val remoteKey = response.cattle["photoObjectKey"] as? String
                val version =
                    (response.cattle["version"] as? Number)?.toLong() ?: animal.serverVersion
                db.cattleDao().upsert(
                    animal.copy(
                        photoRemoteKey = remoteKey,
                        photoContentType = contentType,
                        photoUploadState = ReceiptUploadState.UPLOADED,
                        serverVersion = version,
                        syncState = LocalSyncState.SYNCED,
                        updatedAtMillis = System.currentTimeMillis(),
                    ),
                )
            } catch (_: retrofit2.HttpException) {
                db.cattleDao().upsert(animal.copy(photoUploadState = ReceiptUploadState.FAILED))
            } catch (_: Exception) {
                db.cattleDao().upsert(animal.copy(photoUploadState = ReceiptUploadState.FAILED))
            }
        }
    }

    private fun copyPhoto(farmId: String, cattleId: String, sourcePath: String): String {
        val dir = File(context.filesDir, "cattle_photos/$farmId").apply { mkdirs() }
        val dest = File(dir, "$cattleId.jpg")
        File(sourcePath).copyTo(dest, overwrite = true)
        return dest.absolutePath
    }
}
