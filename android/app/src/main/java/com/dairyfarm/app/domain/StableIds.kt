package com.dairyfarm.app.domain

import java.nio.charset.StandardCharsets
import java.util.UUID

object StableIds {
    /**
     * Must match backend `nameUuidFromBytes` / Android UUID.nameUUIDFromBytes.
     */
    fun nameUuid(name: String): String =
        UUID.nameUUIDFromBytes(name.toByteArray(StandardCharsets.UTF_8)).toString()

    fun expenseCategoryId(farmId: String, slug: String): String =
        nameUuid("dairyfarm.v2.expense_category.$farmId.$slug")

    fun inventoryCategoryId(farmId: String, slug: String): String =
        nameUuid("dairyfarm.v2.inventory_category.$farmId.$slug")

    fun careConsumptionMovementId(activityId: String, lineId: String): String =
        nameUuid("dairyfarm.v2.care_consumption_movement.$activityId.$lineId")

    fun careConsumptionOperationId(parentOutboxOpId: String, lineId: String): String =
        nameUuid("dairyfarm.v2.care_consumption_op.$parentOutboxOpId.$lineId")
}
