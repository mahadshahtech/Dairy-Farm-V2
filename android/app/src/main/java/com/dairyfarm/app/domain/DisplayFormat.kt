package com.dairyfarm.app.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Display-only number formatting for the Android UI.
 *
 * Does **not** change stored/synced values — use [Money] for arithmetic and persistence scales.
 * Currency is always shown as `Rs.` for a consistent client-facing label.
 */
object DisplayFormat {
    const val CURRENCY_LABEL = "Rs."

    private val MODE = RoundingMode.HALF_UP
    private val SYMBOLS = DecimalFormatSymbols(Locale.US).apply {
        groupingSeparator = ','
        decimalSeparator = '.'
    }

    /** Up to 3 dp, trailing zeros removed, with grouping. e.g. `8.25`, `123`, `1,234.5`. */
    fun volume(raw: String?): String {
        val bd = parseOrNull(raw) ?: return "—"
        return formatGrouped(bd, maxFraction = 3)
    }

    /** Volume with unit suffix, default `L`. e.g. `8.25 L`, `123 L`. */
    fun volumeLitres(raw: String?, unit: String = "L"): String {
        val v = volume(raw)
        if (v == "—") return v
        return "$v $unit"
    }

    /**
     * Compose a labelled quantity with a unit exactly once.
     * Prefer this (or [volume] + a unit-appending component) over nesting [volumeLitres]
     * inside another `"… $unit"` template.
     */
    fun withUnit(formattedAmount: String, unit: String = "L"): String {
        val trimmed = formattedAmount.trim()
        if (trimmed == "—" || unit.isBlank()) return trimmed
        if (trimmed.endsWith(" $unit", ignoreCase = true) ||
            trimmed.endsWith(unit, ignoreCase = true)
        ) {
            return trimmed
        }
        return "$trimmed $unit"
    }

    /** Milk sale rate for list/detail copy. e.g. `Rate Rs. 190 / L`. */
    fun rateLabel(raw: String?): String {
        val money = moneyRs(raw)
        if (money == "—") return money
        return "Rate $money / L"
    }

    /**
     * Currency amount with grouping.
     * Whole rupees: no decimals (`2,125`). Otherwise always 2 dp (`500.50`).
     */
    fun moneyAmount(raw: String?): String {
        val bd = parseOrNull(raw) ?: return "—"
        val scaled = bd.setScale(2, MODE)
        return if (scaled.stripTrailingZeros().scale() <= 0) {
            formatGrouped(scaled.setScale(0, MODE), maxFraction = 0)
        } else {
            formatFixed(scaled, fractionDigits = 2)
        }
    }

    /** e.g. `Rs. 2,125`, `Rs. 500.50`. */
    fun moneyRs(raw: String?): String {
        val amount = moneyAmount(raw)
        if (amount == "—") return amount
        return "$CURRENCY_LABEL $amount"
    }

    /**
     * Prefer [moneyRs] for UI. Ignores [currencyCode] so the app always shows `Rs.`
     * (kept for call-site compatibility where farm currency was previously interpolated).
     */
    @Suppress("UNUSED_PARAMETER")
    fun money(currencyCode: String?, raw: String?): String = moneyRs(raw)

    /** e.g. `Rs. 12.5 / L`. */
    fun moneyPerLitre(raw: String?): String {
        val amount = moneyAmount(raw)
        if (amount == "—") return amount
        return "$CURRENCY_LABEL $amount / L"
    }

    /** Whole-number counts with grouping. */
    fun count(value: Int): String = formatGrouped(BigDecimal(value), maxFraction = 0)

    fun count(raw: String?): String {
        val bd = parseOrNull(raw) ?: return "—"
        return formatGrouped(bd.setScale(0, MODE), maxFraction = 0)
    }

    /** Form / settings label hint for currency fields. */
    fun currencyFieldHint(): String = CURRENCY_LABEL

    fun moneyFromFloat(value: Float): String =
        moneyAmount(BigDecimal.valueOf(value.toDouble()).toPlainString())

    fun moneyRsFromFloat(value: Float): String {
        val amount = moneyFromFloat(value)
        if (amount == "—") return amount
        return "$CURRENCY_LABEL $amount"
    }

    private fun parseOrNull(raw: String?): BigDecimal? {
        if (raw.isNullOrBlank() || raw == "—" || raw.equals("null", ignoreCase = true)) {
            return null
        }
        return try {
            BigDecimal(raw.trim().replace(",", ""))
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun formatGrouped(value: BigDecimal, maxFraction: Int): String {
        val scaled = value.setScale(maxFraction, MODE)
        val plain = scaled.stripTrailingZeros().toPlainString()
        val normalized = BigDecimal(plain)
        val pattern = if (maxFraction <= 0) {
            "#,##0"
        } else {
            "#,##0." + "#".repeat(maxFraction)
        }
        val df = DecimalFormat(pattern, SYMBOLS)
        df.maximumFractionDigits = maxFraction
        df.minimumFractionDigits = 0
        df.isGroupingUsed = true
        df.roundingMode = MODE
        return df.format(normalized)
    }

    private fun formatFixed(value: BigDecimal, fractionDigits: Int): String {
        val df = DecimalFormat("#,##0." + "0".repeat(fractionDigits), SYMBOLS)
        df.maximumFractionDigits = fractionDigits
        df.minimumFractionDigits = fractionDigits
        df.isGroupingUsed = true
        df.roundingMode = MODE
        return df.format(value)
    }
}
