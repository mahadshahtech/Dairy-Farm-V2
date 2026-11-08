package com.dairyfarm.app.data.sync

data class SyncPushRequest(
    val operations: List<SyncPushOperationDto>,
)

data class SyncPushOperationDto(
    val operationId: String,
    val entityType: String,
    val op: String,
    val entityId: String,
    val expectedVersion: Long? = null,
    val payload: Map<String, Any?>? = null,
)

/** Kept for SyncProbeRepository Moshi adapter compatibility. */
data class SyncProbePayloadDto(
    val title: String? = null,
    val body: String? = null,
)

data class SyncPushResponse(
    val results: List<SyncOpResultDto>,
)

data class SyncOpResultDto(
    val operationId: String,
    val status: String,
    val entityType: String? = null,
    val entityId: String? = null,
    val version: Long? = null,
    val deleted: Boolean? = null,
    val record: Map<String, Any?>? = null,
    val code: String? = null,
    val message: String? = null,
    val serverVersion: Long? = null,
    val serverRecord: Map<String, Any?>? = null,
)

data class SyncPullResponse(
    val cursor: Long,
    val nextCursor: Long,
    val hasMore: Boolean,
    val changes: List<SyncChangeDto>,
)

data class SyncChangeDto(
    val seq: Long,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val version: Long,
    val payload: Map<String, Any?>?,
    val changedAt: String,
)

object SyncEntities {
    const val SYNC_PROBE = "sync_probe"
    const val CUSTOMER = "customer"
    const val MILK_SALE = "milk_sale"
    const val CUSTOMER_PAYMENT = "customer_payment"
    const val EXPENSE_CATEGORY = "expense_category"
    const val EXPENSE = "expense"
    const val CATTLE = "cattle"
    const val MILK_PRODUCTION = "milk_production"
    const val FEED_TYPE = "feed_type"
    const val FEED_CONSUMPTION = "feed_consumption"
    const val HEALTH_EVENT = "health_event"
    const val BREEDING_EVENT = "breeding_event"
    const val INVENTORY_CATEGORY = "inventory_category"
    const val INVENTORY_ITEM = "inventory_item"
    const val INVENTORY_MOVEMENT = "inventory_movement"
    const val CARE_ACTIVITY = "care_activity"
}
