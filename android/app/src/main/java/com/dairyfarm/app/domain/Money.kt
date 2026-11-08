package com.dairyfarm.app.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Exact decimal helpers for PKR amounts and litre volumes.
 * Never use Double/Float for financial arithmetic.
 */
object Money {
    private val MONEY_SCALE = 2
    private val VOLUME_SCALE = 3
    private val MODE = RoundingMode.HALF_UP

    fun parse(value: String): BigDecimal =
        BigDecimal(value.trim()).setScale(MONEY_SCALE, MODE)

    fun parseVolume(value: String): BigDecimal =
        BigDecimal(value.trim()).setScale(VOLUME_SCALE, MODE)

    fun money2(value: BigDecimal): String =
        value.setScale(MONEY_SCALE, MODE).toPlainString()

    fun volume3(value: BigDecimal): String =
        value.setScale(VOLUME_SCALE, MODE).toPlainString()

    fun computeSaleAmount(litres: String, rate: String): String {
        val amount = parseVolume(litres).multiply(parse(rate))
        return money2(amount)
    }

    fun sum(values: Iterable<String>): String {
        var total = BigDecimal.ZERO.setScale(MONEY_SCALE, MODE)
        for (v in values) {
            total = total.add(parse(v))
        }
        return money2(total)
    }

    fun sumVolumes(values: Iterable<String>): String {
        var total = BigDecimal.ZERO.setScale(VOLUME_SCALE, MODE)
        for (v in values) {
            total = total.add(parseVolume(v))
        }
        return volume3(total)
    }

    fun subtract(a: String, b: String): String =
        money2(parse(a).subtract(parse(b)))

    fun compare(a: String, b: String): Int =
        parse(a).compareTo(parse(b))

    fun isPositive(value: String): Boolean =
        parse(value) > BigDecimal.ZERO
}
