package com.dairyfarm.app.domain

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmDatesTest {
    @Test
    fun todayUsesFarmTimezoneBoundary() {
        // 2026-11-01 02:30 UTC → still 2026-11-01 in Karachi (UTC+5)
        val instant = Instant.parse("2026-11-01T02:30:00Z")
        assertEquals("2026-11-01", FarmDates.today("Asia/Karachi", instant))
        // Same instant is still Oct 31 in America/Los_Angeles (UTC-7)
        assertEquals("2026-10-31", FarmDates.today("America/Los_Angeles", instant))
    }

    @Test
    fun isYmdValidation() {
        assertTrue(FarmDates.isYmd("2026-11-01"))
        assertEquals(false, FarmDates.isYmd("01-11-2026"))
        assertEquals("2026-11", FarmDates.yearMonthOf("2026-11-01"))
    }
}
