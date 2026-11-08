package com.dairyfarm.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpenseMoneyTest {
    @Test
    fun quantityTimesRateMatchesExpenseRule() {
        assertEquals("500.00", Money.computeSaleAmount("12.5", "40.00"))
        assertEquals("33.30", Money.computeSaleAmount("0.333", "100"))
    }
}
