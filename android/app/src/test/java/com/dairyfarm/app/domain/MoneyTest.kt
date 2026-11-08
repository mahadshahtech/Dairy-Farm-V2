package com.dairyfarm.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyTest {
    @Test
    fun litresTimesRateIsExact() {
        assertEquals("1785.00", Money.computeSaleAmount("10.5", "170.00"))
        assertEquals("66.60", Money.computeSaleAmount("0.333", "200"))
    }

    @Test
    fun sumAvoidsFloatDrift() {
        assertEquals("0.30", Money.sum(listOf("0.10", "0.20")))
    }

    @Test
    fun outstandingIsBilledMinusPaid() {
        assertEquals("1300.00", Money.subtract("1800.00", "500.00"))
        assertTrue(Money.compare("100.01", "100.00") > 0)
    }

    @Test
    fun volumeFormatting() {
        assertEquals("12.500", Money.volume3(Money.parseVolume("12.5")))
    }
}
