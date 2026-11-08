package com.dairyfarm.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class StableIdsTest {
    @Test
    fun nameUuidMatchesKnownVector() {
        assertEquals("5d41402a-bc4b-3a76-b971-9d911017c592", StableIds.nameUuid("hello"))
    }

    @Test
    fun expenseCategoryIdIsStablePerFarmAndSlug() {
        val farm = "11111111-1111-1111-1111-111111111111"
        val a = StableIds.expenseCategoryId(farm, "feed_fodder")
        val b = StableIds.expenseCategoryId(farm, "feed_fodder")
        val other = StableIds.expenseCategoryId("22222222-2222-2222-2222-222222222222", "feed_fodder")
        assertEquals(a, b)
        assertNotEquals(a, other)
    }

    @Test
    fun careConsumptionIdsAreStable() {
        val activity = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
        val line = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
        val movement = StableIds.careConsumptionMovementId(activity, line)
        val op = StableIds.careConsumptionOperationId("cccccccc-cccc-cccc-cccc-cccccccccccc", line)
        assertEquals(movement, StableIds.careConsumptionMovementId(activity, line))
        assertEquals(op, StableIds.careConsumptionOperationId("cccccccc-cccc-cccc-cccc-cccccccccccc", line))
    }
}

