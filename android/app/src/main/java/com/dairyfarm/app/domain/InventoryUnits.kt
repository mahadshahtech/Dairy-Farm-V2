package com.dairyfarm.app.domain

import java.math.BigDecimal
import java.math.RoundingMode

object InventoryUnits {
    val ALL = listOf("kg", "g", "L", "ml", "tablet", "bottle", "bag", "piece")

    private val QTY_SCALE = 6
    private val MODE = RoundingMode.HALF_UP

    private val TO_BASE = mapOf(
        "kg" to BigDecimal.ONE,
        "g" to BigDecimal("0.001"),
        "L" to BigDecimal.ONE,
        "ml" to BigDecimal("0.001"),
    )

    fun isSupported(unit: String): Boolean = ALL.contains(unit.trim())

    private fun family(unit: String): String = when (unit) {
        "kg", "g" -> "mass"
        "L", "ml" -> "volume"
        else -> "count"
    }

    fun normalizeQty(value: BigDecimal): String =
        value.setScale(QTY_SCALE, MODE).toPlainString()

    fun toBaseQuantity(
        entryQty: String,
        entryUnit: String,
        baseUnit: String,
        conversionFactors: Map<String, String> = emptyMap(),
    ): String {
        val entry = entryUnit.trim()
        val base = baseUnit.trim()
        require(isSupported(entry) && isSupported(base)) { "unsupported_unit" }
        val qty = BigDecimal(entryQty.trim())
        require(qty > BigDecimal.ZERO) { "quantity_must_be_positive" }
        if (entry == base) return normalizeQty(qty)

        val ef = family(entry)
        val bf = family(base)
        if (ef == bf && (ef == "mass" || ef == "volume")) {
            val entryCanonical = qty.multiply(TO_BASE.getValue(entry))
            val baseFactor = TO_BASE.getValue(base)
            return normalizeQty(entryCanonical.divide(baseFactor, QTY_SCALE, MODE))
        }

        val factorRaw = conversionFactors[entry]
            ?: throw IllegalArgumentException("missing_conversion_factor")
        val factor = BigDecimal(factorRaw.trim())
        require(factor > BigDecimal.ZERO) { "invalid_conversion_factor" }
        return normalizeQty(qty.multiply(factor))
    }

    fun signedBaseDelta(
        movementType: String,
        baseQty: String,
        sign: String? = null,
        signedQtyDeltaBase: String? = null,
    ): String {
        val magnitude = BigDecimal(baseQty.trim())
        require(magnitude > BigDecimal.ZERO) { "quantity_must_be_positive" }
        return when (movementType) {
            "RECEIPT" -> normalizeQty(magnitude)
            "WASTE", "CONSUMPTION" -> normalizeQty(magnitude.negate())
            "ADJUSTMENT", "CORRECTION" -> {
                if (!signedQtyDeltaBase.isNullOrBlank()) {
                    val signed = BigDecimal(signedQtyDeltaBase.trim())
                    require(signed.compareTo(BigDecimal.ZERO) != 0) { "qtyDeltaBase must be non-zero" }
                    normalizeQty(signed)
                } else when (sign) {
                    "+" -> normalizeQty(magnitude)
                    "-" -> normalizeQty(magnitude.negate())
                    else -> throw IllegalArgumentException("adjustment requires sign or signed qtyDeltaBase")
                }
            }
            else -> throw IllegalArgumentException("invalid_movement_type")
        }
    }
}
