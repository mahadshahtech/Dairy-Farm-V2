package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.LocalSyncState
import com.dairyfarm.app.data.local.ReceiptUploadState
import com.dairyfarm.app.data.local.entity.BreedingEventEntity
import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.HealthEventEntity
import com.dairyfarm.app.data.local.entity.LocalAlertStateEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertCalculatorTest {
    private val farmId = "farm-1"
    private val cattleId = "cow-1"

    private fun cattle() = CattleEntity(
        id = cattleId,
        farmId = farmId,
        tag = "C-1",
        name = "Ganga",
        status = "ACTIVE",
        photoUploadState = ReceiptUploadState.NONE,
        serverVersion = 1,
        deleted = false,
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )

    @Test
    fun dedupesByAlertKey_andHonorsDismiss() {
        val health = HealthEventEntity(
            id = "h1",
            farmId = farmId,
            cattleId = cattleId,
            eventType = "VACCINATION",
            eventDate = "2026-01-01",
            title = "FMD",
            nextDueDate = "2026-10-20",
            serverVersion = 1,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SYNCED,
            updatedAtMillis = 1,
            createdAtMillis = 1,
        )
        val states = listOf(
            LocalAlertStateEntity(
                id = "s1",
                farmId = farmId,
                alertKey = "vacc_or_due:h1:2026-10-20",
                status = "DISMISSED",
                updatedAtMillis = 1,
            ),
        )
        val alerts = AlertCalculator.compute(
            today = "2026-10-20",
            cattle = listOf(cattle()),
            health = listOf(health),
            breeding = emptyList(),
            productions = emptyList(),
            states = states,
            prefs = AlertPrefs(missingProductionLookbackDays = 0),
        )
        assertFalse(alerts.any { it.alertKey == "vacc_or_due:h1:2026-10-20" })
    }

    @Test
    fun heatReminder_andProductionDrop() {
        val breeding = BreedingEventEntity(
            id = "b1",
            farmId = farmId,
            cattleId = cattleId,
            eventType = "HEAT",
            eventDate = "2026-10-01",
            serverVersion = 1,
            voided = false,
            deleted = false,
            syncState = LocalSyncState.SYNCED,
            updatedAtMillis = 1,
            createdAtMillis = 1,
        )
        val productions = listOf(
            prod("2026-10-13", "10.000"),
            prod("2026-10-14", "10.000"),
            prod("2026-10-15", "10.000"),
            prod("2026-10-16", "10.000"),
            prod("2026-10-17", "10.000"),
            prod("2026-10-18", "10.000"),
            prod("2026-10-19", "4.000"),
        )
        val alerts = AlertCalculator.compute(
            today = "2026-10-20",
            cattle = listOf(cattle()),
            health = emptyList(),
            breeding = listOf(breeding),
            productions = productions,
            states = emptyList(),
            prefs = AlertPrefs(
                missingProductionLookbackDays = 0,
                productionDropThreshold = BigDecimal("0.30"),
            ),
        )
        assertTrue(alerts.any { it.type == "BREEDING_REMINDER" })
        assertTrue(alerts.any { it.type == "PRODUCTION_DROP" })
        assertEquals(
            1,
            alerts.count { it.alertKey == "prod_drop:$cattleId:2026-10-19" },
        )
    }

    @Test
    fun alertsDisabled_returnsEmpty() {
        val alerts = AlertCalculator.compute(
            today = "2026-10-20",
            cattle = listOf(cattle()),
            health = emptyList(),
            breeding = emptyList(),
            productions = emptyList(),
            states = emptyList(),
            prefs = AlertPrefs(alertsEnabled = false),
        )
        assertTrue(alerts.isEmpty())
    }

    private fun prod(date: String, litres: String) = MilkProductionEntity(
        id = "p-$date",
        farmId = farmId,
        cattleId = cattleId,
        productionDate = date,
        session = "MORNING",
        litres = litres,
        serverVersion = 1,
        voided = false,
        deleted = false,
        syncState = LocalSyncState.SYNCED,
        updatedAtMillis = 1,
        createdAtMillis = 1,
    )
}
