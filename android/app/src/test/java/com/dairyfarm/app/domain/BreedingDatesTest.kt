package com.dairyfarm.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BreedingDatesTest {
    @Test
    fun expectedCalving_usesDocumentedGestationDefault() {
        assertEquals(280, BreedingDates.DEFAULT_GESTATION_DAYS)
        assertEquals("2026-10-08", BreedingDates.expectedCalving("2026-01-01"))
    }

    @Test
    fun pregnancyCheck_usesDocumentedOffset() {
        assertEquals(30, BreedingDates.DEFAULT_PREGNANCY_CHECK_DAYS)
        assertEquals("2026-01-31", BreedingDates.pregnancyCheckDue("2026-01-01"))
    }

    @Test
    fun heatCycle_defaultIs21() {
        assertEquals(21, BreedingDates.DEFAULT_HEAT_CYCLE_DAYS)
        assertEquals("2026-01-22", BreedingDates.addDays("2026-01-01", 21))
    }
}
