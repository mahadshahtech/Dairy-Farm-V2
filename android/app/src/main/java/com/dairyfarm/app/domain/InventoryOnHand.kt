package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.entity.InventoryMovementEntity
import java.math.BigDecimal
import java.math.RoundingMode

object InventoryOnHand {
    private val SCALE = 6
    private val MODE = RoundingMode.HALF_UP

    fun sumMovements(movements: Iterable<InventoryMovementEntity>): String {
        var total = BigDecimal.ZERO.setScale(SCALE, MODE)
        for (m in movements) {
            if (m.deleted || m.voided) continue
            total = total.add(BigDecimal(m.qtyDeltaBase.trim()))
        }
        return total.setScale(SCALE, MODE).toPlainString()
    }

    /**
     * Reject if [proposedDeltaBase] would drive on-hand below zero (mirrors server).
     */
    fun wouldGoNegative(currentOnHandBase: String, proposedDeltaBase: String): Boolean {
        val after = BigDecimal(currentOnHandBase.trim())
            .add(BigDecimal(proposedDeltaBase.trim()))
        return after < BigDecimal.ZERO
    }

    fun isLowStock(onHandBase: String, reorderLevel: String): Boolean {
        val level = BigDecimal(reorderLevel.trim())
        if (level <= BigDecimal.ZERO) return false
        return BigDecimal(onHandBase.trim()) <= level
    }

    fun rejectsOutboundLocally(movementType: String, deltaBase: String): Boolean {
        if (movementType != "WASTE" && movementType != "ADJUSTMENT" && movementType != "CORRECTION") {
            return false
        }
        return BigDecimal(deltaBase.trim()) < BigDecimal.ZERO
    }
}
