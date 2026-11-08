package com.dairyfarm.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayFormatTest {

    @Test
    fun volume_stripsTrailingZerosUpTo3Dp() {
        assertEquals("123", DisplayFormat.volume("123.000"))
        assertEquals("8.25", DisplayFormat.volume("8.250"))
        assertEquals("12.5", DisplayFormat.volume("12.500"))
        assertEquals("0.001", DisplayFormat.volume("0.001"))
        assertEquals("0", DisplayFormat.volume("0.000"))
        assertEquals("1,234.567", DisplayFormat.volume("1234.567"))
    }

    @Test
    fun volumeLitres_appendsUnit() {
        assertEquals("123 L", DisplayFormat.volumeLitres("123.000"))
        assertEquals("8.25 L", DisplayFormat.volumeLitres("8.250"))
        assertEquals("12.5 L", DisplayFormat.volumeLitres("12.500"))
    }

    @Test
    fun volume_forUnitAppendingComponents_hasNoUnitSuffix() {
        // SessionMetricCard appends " L" — callers must pass bare volume.
        assertEquals("23.75", DisplayFormat.volume("23.750"))
        assertEquals("0", DisplayFormat.volume("0.000"))
        assertEquals(false, DisplayFormat.volume("23.750").endsWith(" L"))
    }

    @Test
    fun withUnit_neverDuplicatesUnit() {
        assertEquals("23.75 L", DisplayFormat.withUnit(DisplayFormat.volume("23.750")))
        assertEquals("23.75 L", DisplayFormat.withUnit(DisplayFormat.volumeLitres("23.750")))
        assertEquals("0 L", DisplayFormat.withUnit(DisplayFormat.volume("0.000")))
        assertEquals("—", DisplayFormat.withUnit("—"))
        // SessionMetricCard-style composition must match withUnit.
        assertEquals(
            DisplayFormat.withUnit(DisplayFormat.volume("23.750")),
            "${DisplayFormat.volume("23.750")} L",
        )
    }

    @Test
    fun rateLabel_usesRsWithoutTrailingWholeCents() {
        assertEquals("Rate Rs. 190 / L", DisplayFormat.rateLabel("190.00"))
        assertEquals("Rate Rs. 180 / L", DisplayFormat.rateLabel("180.00"))
        assertEquals("Rate Rs. 190.50 / L", DisplayFormat.rateLabel("190.50"))
        assertEquals("—", DisplayFormat.rateLabel(null))
    }

    @Test
    fun moneyRs_stripsWholeZerosKeepsCentsAndGrouping() {
        assertEquals("Rs. 2,125", DisplayFormat.moneyRs("2125.00"))
        assertEquals("Rs. 500.50", DisplayFormat.moneyRs("500.50"))
        assertEquals("Rs. 500.50", DisplayFormat.moneyRs("500.5"))
        assertEquals("Rs. 0", DisplayFormat.moneyRs("0.00"))
        assertEquals("Rs. 1,234,567.89", DisplayFormat.moneyRs("1234567.89"))
    }

    @Test
    fun money_ignoresCurrencyCodeAndAlwaysUsesRs() {
        assertEquals("Rs. 100", DisplayFormat.money("PKR", "100.00"))
        assertEquals("Rs. 100", DisplayFormat.money("USD", "100.00"))
    }

    @Test
    fun moneyPerLitre() {
        assertEquals("Rs. 12.50 / L", DisplayFormat.moneyPerLitre("12.50"))
        assertEquals("—", DisplayFormat.moneyPerLitre(null))
    }

    @Test
    fun counts_areWholeWithGrouping() {
        assertEquals("0", DisplayFormat.count(0))
        assertEquals("3", DisplayFormat.count(3))
        assertEquals("1,250", DisplayFormat.count(1250))
        assertEquals("1,000", DisplayFormat.count("1000.4"))
    }

    @Test
    fun negatives() {
        assertEquals("-8.25", DisplayFormat.volume("-8.250"))
        assertEquals("Rs. -500.50", DisplayFormat.moneyRs("-500.50"))
        assertEquals("-12", DisplayFormat.count(-12))
    }

    @Test
    fun blankAndInvalidBecomeEmDash() {
        assertEquals("—", DisplayFormat.volume(null))
        assertEquals("—", DisplayFormat.volume(""))
        assertEquals("—", DisplayFormat.moneyRs("not-a-number"))
        assertEquals("—", DisplayFormat.count(null))
    }

    @Test
    fun moneyFromFloat() {
        assertEquals("Rs. 1,625", DisplayFormat.moneyRsFromFloat(1625f))
    }

    @Test
    fun storageHelpersStillKeepFullScale() {
        // Display must not change Money persistence formatting.
        assertEquals("12.500", Money.volume3(Money.parseVolume("12.5")))
        assertEquals("500.50", Money.money2(Money.parse("500.5")))
    }
}
