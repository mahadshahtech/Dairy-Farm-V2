package com.dairyfarm.app.data.sync

import android.content.Context
import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.OutboxStatus
import com.dairyfarm.app.data.local.ReceiptUploadState
import com.dairyfarm.app.data.local.entity.ExpenseCategoryEntity
import com.dairyfarm.app.data.local.entity.ExpenseEntity
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.domain.Money
import com.dairyfarm.app.domain.StableIds
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ExpenseApi {
    @GET("v1/expense-categories")
    suspend fun listCategories(
        @Query("includeInactive") includeInactive: Boolean = true,
    ): ExpenseCategoriesResponse

    @POST("v1/expenses/{expenseId}/receipt")
    suspend fun uploadReceipt(
        @Path("expenseId") expenseId: String,
        @Body body: ReceiptUploadRequest,
    ): ExpenseReceiptResponse
}

data class ExpenseCategoriesResponse(val categories: List<Map<String, Any?>>)
data class ReceiptUploadRequest(
    val contentType: String,
    val dataBase64: String,
    val expectedVersion: Long,
)
data class ExpenseReceiptResponse(val expense: Map<String, Any?>)

data class ExpenseTotals(
    val totalAmount: String,
    val count: Int,
    val byCategory: Map<String, String>,
)

@Singleton
class ExpenseRepository @Inject constructor(
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
    private val expenseApi: ExpenseApi,
    @ApplicationContext private val context: Context,
    moshi: Moshi,
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    suspend fun observeCategories(farmId: String, includeInactive: Boolean = false): Flow<List<ExpenseCategoryEntity>> =
        dbManager.dbForFarm(farmId).expenseCategoryDao().observe(farmId, includeInactive)

    suspend fun observeExpenses(
        farmId: String,
        categoryId: String = "",
        fromDate: String = "",
        toDate: String = "",
        query: String = "",
    ): Flow<List<ExpenseEntity>> =
        dbManager.dbForFarm(farmId).expenseDao()
            .observeFiltered(farmId, categoryId, fromDate, toDate, query.trim())

    suspend fun getExpense(farmId: String, id: String): ExpenseEntity? =
        dbManager.dbForFarm(farmId).expenseDao().get(id)

    suspend fun getCategory(farmId: String, id: String): ExpenseCategoryEntity? =
        dbManager.dbForFarm(farmId).expenseCategoryDao().get(id)

    suspend fun totalsInRange(farmId: String, fromDate: String, toDate: String): ExpenseTotals {
        val rows = dbManager.dbForFarm(farmId).expenseDao().listInRange(farmId, fromDate, toDate)
        val byCategory = mutableMapOf<String, String>()
        for (row in rows) {
            val prev = byCategory[row.categoryId] ?: "0.00"
            byCategory[row.categoryId] = Money.sum(listOf(prev, row.amount))
        }
        return ExpenseTotals(
            totalAmount = Money.sum(rows.map { it.amount }),
            count = rows.size,
            byCategory = byCategory,
        )
    }

    /** Instant local defaults — safe to call before painting Expenses UI. */
    suspend fun ensureLocalCategories(farmId: String) {
        seedLocalDefaults(farmId)
        reconcileDefaultCategoryIds(farmId)
    }

    /** Network reconcile; may throw / take time — call after local UI is shown. */
    suspend fun syncRemoteCategories(farmId: String, canManageCategories: Boolean) {
        try {
            val remote = expenseApi.listCategories(includeInactive = true)
            applyRemoteCategories(farmId, remote.categories)
            reconcileDefaultCategoryIds(farmId)
        } catch (_: Exception) {
            // Offline — local stable seeds remain authoritative until sync
        }
        @Suppress("UNUSED_EXPRESSION")
        canManageCategories
    }

    /**
     * Seeds/reconciles default categories using **stable IDs** shared with the server.
     * Legacy random-id rows with the same name are remapped so expenses stay linked.
     */
    suspend fun ensureCategories(farmId: String, canManageCategories: Boolean) {
        ensureLocalCategories(farmId)
        syncRemoteCategories(farmId, canManageCategories)
    }

    private suspend fun applyRemoteCategories(farmId: String, remote: List<Map<String, Any?>>) {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        for (raw in remote) {
            val id = raw["id"] as? String ?: continue
            val name = raw["name"] as? String ?: continue
            db.expenseCategoryDao().upsert(
                ExpenseCategoryEntity(
                    id = id,
                    farmId = farmId,
                    name = name,
                    sortOrder = (raw["sortOrder"] as? Number)?.toInt() ?: 0,
                    isSystemDefault = raw["isSystemDefault"] as? Boolean ?: false,
                    status = raw["status"] as? String ?: "ACTIVE",
                    serverVersion = (raw["version"] as? Number)?.toLong() ?: 1,
                    deleted = raw["deletedAt"] != null,
                    syncState = LocalSyncState.SYNCED,
                    updatedAtMillis = now,
                    createdAtMillis = now,
                ),
            )
        }
    }

    suspend fun reconcileDefaultCategoryIds(farmId: String) {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        for (def in ExpenseDefaults.CATEGORIES) {
            val stableId = StableIds.expenseCategoryId(farmId, def.slug)
            val byName = db.expenseCategoryDao().listByName(farmId, def.name)
            for (legacy in byName) {
                if (legacy.id == stableId) continue
                db.expenseDao().remapCategory(farmId, legacy.id, stableId, now)
                db.syncOutboxDao().remapEntityId(
                    SyncEntities.EXPENSE_CATEGORY,
                    legacy.id,
                    stableId,
                    now,
                )
                // Remap expense outbox payloads that reference old category id is best-effort;
                // expenses table FK is what matters for ledger math.
                db.expenseCategoryDao().deleteById(legacy.id)
            }
            if (db.expenseCategoryDao().get(stableId) == null) {
                db.expenseCategoryDao().upsert(
                    ExpenseCategoryEntity(
                        id = stableId,
                        farmId = farmId,
                        name = def.name,
                        sortOrder = ExpenseDefaults.CATEGORIES.indexOf(def),
                        isSystemDefault = true,
                        status = "ACTIVE",
                        serverVersion = 0,
                        deleted = false,
                        syncState = LocalSyncState.SAVED_OFFLINE,
                        updatedAtMillis = now,
                        createdAtMillis = now,
                    ),
                )
            }
        }
    }

    private suspend fun seedLocalDefaults(farmId: String) {
        val db = dbManager.dbForFarm(farmId)
        val now = System.currentTimeMillis()
        ExpenseDefaults.CATEGORIES.forEachIndexed { index, def ->
            val id = StableIds.expenseCategoryId(farmId, def.slug)
            if (db.expenseCategoryDao().get(id) != null) return@forEachIndexed
            db.expenseCategoryDao().upsert(
                ExpenseCategoryEntity(
                    id = id,
                    farmId = farmId,
                    name = def.name,
                    sortOrder = index,
                    isSystemDefault = true,
                    status = "ACTIVE",
                    serverVersion = 0,
                    deleted = false,
                    syncState = LocalSyncState.SAVED_OFFLINE,
                    updatedAtMillis = now,
                    createdAtMillis = now,
                ),
            )
        }
    }

    suspend fun upsertCategoryOffline(
        farmId: String,
        id: String? = null,
        name: String,
        status: String,
        sortOrder: Int,
        expectedVersion: Long = 0,
    ): ExpenseCategoryEntity {
        require(name.isNotBlank()) { "Category name is required" }
        val now = System.currentTimeMillis()
        val categoryId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) getCategory(farmId, id) else null
        val entity = ExpenseCategoryEntity(
            id = categoryId,
            farmId = farmId,
            name = name.trim(),
            sortOrder = sortOrder,
            isSystemDefault = existing?.isSystemDefault ?: false,
            status = status,
            serverVersion = existing?.serverVersion ?: 0,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.EXPENSE_CATEGORY,
            entityId = categoryId,
            op = "upsert",
            payloadJson = mapAdapter.toJson(
                mapOf(
                    "name" to entity.name,
                    "sortOrder" to entity.sortOrder,
                    "status" to entity.status,
                    "isSystemDefault" to entity.isSystemDefault,
                ),
            ),
            expectedVersion = if (existing == null) 0 else expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveCategoryAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
        return entity
    }

    suspend fun saveExpenseOffline(
        farmId: String,
        userId: String?,
        id: String? = null,
        categoryId: String,
        expenseDate: String,
        description: String,
        quantity: String,
        unit: String,
        rate: String,
        notes: String?,
        receiptSourcePath: String? = null,
        expectedVersion: Long = 0,
    ): ExpenseEntity {
        require(description.isNotBlank()) { "Description is required" }
        val amount = Money.computeSaleAmount(quantity, rate)
        val now = System.currentTimeMillis()
        val expenseId = id ?: UUID.randomUUID().toString()
        val existing = if (id != null) getExpense(farmId, id) else null

        var receiptLocal = existing?.receiptLocalPath
        var receiptUpload = existing?.receiptUploadState ?: ReceiptUploadState.NONE
        if (receiptSourcePath != null) {
            receiptLocal = copyReceiptToPrivateStorage(farmId, expenseId, receiptSourcePath)
            receiptUpload = ReceiptUploadState.PENDING
        }

        val entity = ExpenseEntity(
            id = expenseId,
            farmId = farmId,
            categoryId = categoryId,
            expenseDate = expenseDate,
            description = description.trim(),
            quantity = Money.volume3(Money.parseVolume(quantity)),
            unit = unit.ifBlank { "unit" },
            rate = Money.money2(Money.parse(rate)),
            amount = amount,
            notes = notes?.trim()?.ifBlank { null },
            receiptLocalPath = receiptLocal,
            receiptRemoteKey = existing?.receiptRemoteKey,
            receiptContentType = existing?.receiptContentType,
            receiptUploadState = receiptUpload,
            serverVersion = existing?.serverVersion ?: 0,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SAVED_OFFLINE,
            createdByUserId = existing?.createdByUserId ?: userId,
            updatedByUserId = userId,
            updatedAtMillis = now,
            createdAtMillis = existing?.createdAtMillis ?: now,
        )
        val payload = mapOf(
            "categoryId" to categoryId,
            "expenseDate" to expenseDate,
            "description" to entity.description,
            "quantity" to entity.quantity,
            "unit" to entity.unit,
            "rate" to entity.rate,
            "notes" to entity.notes,
            "receiptObjectKey" to entity.receiptRemoteKey,
            "receiptContentType" to entity.receiptContentType,
        )
        val outbox = SyncOutboxEntity(
            operationId = UUID.randomUUID().toString(),
            farmId = farmId,
            entityType = SyncEntities.EXPENSE,
            entityId = expenseId,
            op = "upsert",
            payloadJson = mapAdapter.toJson(payload),
            expectedVersion = if (existing == null) 0 else expectedVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveExpenseAndOutbox(farmId, entity, outbox)
        syncScheduler.enqueueImmediateSync()
        return entity
    }

    suspend fun voidExpenseOffline(farmId: String, expenseId: String) {
        val existing = getExpense(farmId, expenseId) ?: return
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
            entityType = SyncEntities.EXPENSE,
            entityId = expenseId,
            op = "delete",
            payloadJson = null,
            expectedVersion = existing.serverVersion,
            status = OutboxStatus.PENDING,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        dbManager.saveExpenseAndOutbox(farmId, voided, outbox)
        syncScheduler.enqueueImmediateSync()
    }

    suspend fun uploadPendingReceipts(farmId: String) {
        val db = dbManager.dbForFarm(farmId)
        val pending = db.expenseDao().pendingReceiptUploads(farmId, limit = 10)
        for (expense in pending) {
            val path = expense.receiptLocalPath ?: continue
            val file = File(path)
            if (!file.exists()) {
                db.expenseDao().upsert(expense.copy(receiptUploadState = ReceiptUploadState.FAILED))
                continue
            }
            if (expense.serverVersion <= 0) continue // wait until row synced
            db.expenseDao().upsert(expense.copy(receiptUploadState = ReceiptUploadState.UPLOADING))
            try {
                val bytes = file.readBytes()
                val contentType = expense.receiptContentType ?: guessContentType(file.name)
                val response = expenseApi.uploadReceipt(
                    expense.id,
                    ReceiptUploadRequest(
                        contentType = contentType,
                        dataBase64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP),
                        expectedVersion = expense.serverVersion,
                    ),
                )
                val remoteKey = response.expense["receiptObjectKey"] as? String
                val version = (response.expense["version"] as? Number)?.toLong() ?: expense.serverVersion
                db.expenseDao().upsert(
                    expense.copy(
                        receiptRemoteKey = remoteKey,
                        receiptContentType = contentType,
                        receiptUploadState = ReceiptUploadState.UPLOADED,
                        serverVersion = version,
                        syncState = LocalSyncState.SYNCED,
                        updatedAtMillis = System.currentTimeMillis(),
                    ),
                )
            } catch (e: HttpException) {
                db.expenseDao().upsert(expense.copy(receiptUploadState = ReceiptUploadState.FAILED))
            } catch (_: Exception) {
                db.expenseDao().upsert(expense.copy(receiptUploadState = ReceiptUploadState.FAILED))
            }
        }
    }

    private fun copyReceiptToPrivateStorage(farmId: String, expenseId: String, sourcePath: String): String {
        val dir = File(context.filesDir, "receipts/$farmId").apply { mkdirs() }
        val dest = File(dir, "$expenseId.jpg")
        File(sourcePath).copyTo(dest, overwrite = true)
        return dest.absolutePath
    }

    private fun guessContentType(name: String): String = when {
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".webp", true) -> "image/webp"
        else -> "image/jpeg"
    }
}
