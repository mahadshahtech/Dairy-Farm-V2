package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryOnHandTest {
    private fun movement(qtyDelta: String, voided: Boolean = false, deleted: Boolean = false) =
        InventoryMovementEntity(
            id = "m1",
            farmId = "f",
            itemId = "i",
            movementType = "RECEIPT",
            businessDate = "2026-01-01",
            entryQty = "1.000",
            entryUnit = "kg",
            qtyDeltaBase = qtyDelta,
            operationId = "op",
            voided = voided,
            deleted = deleted,
            syncState = LocalSyncState.SYNCED,
            updatedAtMillis = 0,
            createdAtMillis = 0,
        )

    @Test
    fun sumIgnoresVoidedAndDeleted() {
        val sum = InventoryOnHand.sumMovements(
            listOf(
                movement("5.000000"),
                movement("-2.000000", voided = true),
                movement("3.000000", deleted = true),
                movement("1.500000"),
            ),
        )
        assertEquals("6.500000", sum)
    }

    @Test
    fun rejectsNegativeOutboundWouldGoNegative() {
        assertTrue(InventoryOnHand.wouldGoNegative("2.000000", "-3.000000"))
        assertFalse(InventoryOnHand.wouldGoNegative("5.000000", "-3.000000"))
    }

    @Test
    fun includesConsumptionInSum() {
        val sum = InventoryOnHand.sumMovements(
            listOf(
                movement("10.000000"),
                movement("-2.000000").copy(movementType = "CONSUMPTION"),
            ),
        )
        assertEquals("8.000000", sum)
    }

    @Test
    fun rejectsOutboundLocallyForWasteAndNegativeAdjust() {
        assertTrue(InventoryOnHand.rejectsOutboundLocally("WASTE", "-1.000000"))
        assertTrue(InventoryOnHand.rejectsOutboundLocally("ADJUSTMENT", "-0.500000"))
        assertFalse(InventoryOnHand.rejectsOutboundLocally("RECEIPT", "1.000000"))
        assertFalse(InventoryOnHand.rejectsOutboundLocally("ADJUSTMENT", "1.000000"))
    }
}
