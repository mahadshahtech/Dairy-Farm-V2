package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionAnalyticsTest {
    @Test
    fun missingAnimalsOmittedAndUnreconciledLabeled() {
        val cattle = listOf(
            cow("c1", "A1"),
            cow("c2", "A2"),
        )
        val prods = listOf(
            prod("p1", "c1", "2026-10-01", "MORNING", "10.000"),
            prod("p2", "c1", "2026-10-01", "EVENING", "5.000"),
        )
        val sales = listOf(
            sale("s1", "2026-10-01", "12.000"),
        )
        val snap = ProductionAnalytics.compute(
            fromDate = "2026-10-01",
            toDate = "2026-10-31",
            productions = prods,
            sales = sales,
            cattle = cattle,
        )
        assertEquals("15.000", snap.totalLitresProduced)
        assertEquals("12.000", snap.litresSold)
        assertEquals("3.000", snap.unreconciledVolume)
        assertEquals(1, snap.animalsWithProduction.size)
        assertEquals("A1", snap.highestProducers.first().tag)
        assertEquals(2, snap.activeMilkingCattleCount)
        assertEquals("10.000", snap.bySession["MORNING"])
        assertEquals("5.000", snap.bySession["EVENING"])
        assertEquals("0.000", snap.bySession["AFTERNOON"])
    }

    @Test
    fun costPerLitreProducedHandlesZero() {
        assertNull(FinanceCalculator.costPerLitreProduced("100.00", "0.000"))
        assertEquals("5.00", FinanceCalculator.costPerLitreProduced("100.00", "20.000"))
    }

    @Test
    fun averageUsesOnlyDaysWithData() {
        val prods = listOf(
            prod("p1", "c1", "2026-10-01", "MORNING", "10.000"),
            prod("p2", "c1", "2026-10-03", "MORNING", "20.000"),
        )
        val snap = ProductionAnalytics.compute(
            fromDate = "2026-10-01",
            toDate = "2026-10-31",
            productions = prods,
            sales = emptyList(),
            cattle = listOf(cow("c1", "A1")),
        )
        assertEquals("15.000", snap.averageDailyOnRecordedDays)
        assertTrue(snap.animalsWithProduction.none { it.tag == "missing" })
    }

    private fun cow(id: String, tag: String) = CattleEntity(
        id = id,
        farmId = "f",
        tag = tag,
        status = "ACTIVE",
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )

    private fun prod(
        id: String,
        cattleId: String,
        date: String,
        session: String,
        litres: String,
    ) = MilkProductionEntity(
        id = id,
        farmId = "f",
        cattleId = cattleId,
        productionDate = date,
        session = session,
        litres = litres,
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )

    private fun sale(id: String, date: String, litres: String) = MilkSaleEntity(
        id = id,
        farmId = "f",
        customerId = "c",
        saleDate = date,
        litres = litres,
        rate = "100.00",
        amount = Money.computeSaleAmount(litres, "100.00"),
        saleType = "CASH",
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )
}
