package com.dairyfarm.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmActivityDisplayTest {
    private fun row(
        id: String,
        kind: FarmActivityKind = FarmActivityKind.CARE_FEED,
        status: FarmActivityDisplayStatus = FarmActivityDisplayStatus.SYNCED,
        date: String = "2026-10-20",
        tag: String? = "T-1",
        name: String? = "Owner",
    ) = FarmActivityRow(
        id = id,
        kind = kind,
        sourceId = id,
        title = "Feed · Silage",
        summary = "Tag ${tag.orEmpty()} · 10 kg",
        cattleId = "c1",
        cattleTag = tag,
        occurredDate = date,
        createdAtMillis = 1L,
        updatedAtMillis = 1L,
        createdByName = name,
        status = status,
    )

    @Test
    fun mergePrefersLocalPendingStatus() {
        val local = listOf(row("care_line:1", status = FarmActivityDisplayStatus.PENDING))
        val remote = listOf(row("care_line:1", status = FarmActivityDisplayStatus.SYNCED, name = "Ali"))
        val merged = FarmActivityDisplay.mergeById(local, remote)
        assertEquals(1, merged.size)
        assertEquals(FarmActivityDisplayStatus.PENDING, merged[0].status)
        assertEquals("Ali", merged[0].createdByName)
    }

    @Test
    fun mergeDoesNotDuplicateIds() {
        val local = listOf(row("care_line:1"), row("health:2", kind = FarmActivityKind.HEALTH))
        val remote = listOf(row("care_line:1"), row("health:2", kind = FarmActivityKind.HEALTH))
        val merged = FarmActivityDisplay.mergeById(local, remote)
        assertEquals(2, merged.size)
    }

    @Test
    fun filterByKindAndQuery() {
        val rows = listOf(
            row("a", kind = FarmActivityKind.CARE_FEED, tag = "Alpha"),
            row("b", kind = FarmActivityKind.HEALTH, tag = "Beta"),
        )
        val filtered = FarmActivityDisplay.filterRows(
            rows = rows,
            query = "alpha",
            kind = FarmActivityKind.CARE_FEED,
            status = null,
            cattleId = null,
            fromDate = "",
            toDate = "",
            employeeUserId = null,
        )
        assertEquals(1, filtered.size)
        assertEquals("a", filtered[0].id)
    }

    @Test
    fun voidedStatusMapped() {
        assertEquals(
            FarmActivityDisplayStatus.VOIDED,
            FarmActivityDisplay.statusFromLocal(
                com.dairyfarm.app.data.local.LocalSyncState.SYNCED,
                voided = true,
            ),
        )
        assertTrue(
            FarmActivityDisplay.statusLabel(FarmActivityDisplayStatus.NEEDS_ATTENTION)
                .contains("attention", ignoreCase = true),
        )
    }
}
