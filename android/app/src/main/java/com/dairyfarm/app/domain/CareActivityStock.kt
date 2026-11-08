package com.dairyfarm.app.domain

import java.math.BigDecimal
import java.math.RoundingMode

object CareActivityStock {
    private val SCALE = 6
    private val MODE = RoundingMode.HALF_UP

    data class LineNeed(val itemId: String, val qtyBase: String)

    fun aggregateNeedByItem(lines: Iterable<LineNeed>): Map<String, BigDecimal> {
        val out = linkedMapOf<String, BigDecimal>()
        for (line in lines) {
            val add = BigDecimal(line.qtyBase.trim())
            out[line.itemId] = (out[line.itemId] ?: BigDecimal.ZERO).add(add)
        }
        return out
    }

    fun findInsufficientItem(
        needByItem: Map<String, BigDecimal>,
        onHandByItem: Map<String, String>,
    ): String? {
        for ((itemId, need) in needByItem) {
            val onHand = BigDecimal(onHandByItem[itemId]?.trim() ?: "0")
            if (onHand.setScale(SCALE, MODE) < need.setScale(SCALE, MODE)) {
                return itemId
            }
        }
        return null
    }
}
