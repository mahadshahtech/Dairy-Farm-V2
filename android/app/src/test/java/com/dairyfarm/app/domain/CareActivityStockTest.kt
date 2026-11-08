package com.dairyfarm.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CareActivityStockTest {
    @Test
    fun aggregatesNeedByItem() {
        val map = CareActivityStock.aggregateNeedByItem(
            listOf(
                CareActivityStock.LineNeed("item-a", "2.000000"),
                CareActivityStock.LineNeed("item-a", "1.500000"),
                CareActivityStock.LineNeed("item-b", "3.000000"),
            ),
        )
        assertEquals("3.500000", map["item-a"]!!.toPlainString())
        assertEquals("3.000000", map["item-b"]!!.toPlainString())
    }

    @Test
    fun findsInsufficientItem() {
        val need = CareActivityStock.aggregateNeedByItem(
            listOf(CareActivityStock.LineNeed("item-a", "5.000000")),
        )
        assertNull(
            CareActivityStock.findInsufficientItem(
                need,
                mapOf("item-a" to "10.000000"),
            ),
        )
        assertEquals(
            "item-a",
            CareActivityStock.findInsufficientItem(
                need,
                mapOf("item-a" to "4.000000"),
            ),
        )
    }
}
