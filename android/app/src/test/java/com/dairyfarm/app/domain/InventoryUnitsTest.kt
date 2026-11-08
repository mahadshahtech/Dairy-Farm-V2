package com.dairyfarm.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryUnitsTest {
    @Test
    fun gConvertsToKgBase() {
        assertEquals("1.000000", InventoryUnits.toBaseQuantity("1000", "g", "kg"))
        assertEquals("1000.000000", InventoryUnits.toBaseQuantity("1000", "g", "g"))
    }

    @Test
    fun mlConvertsToLBase() {
        assertEquals("2.000000", InventoryUnits.toBaseQuantity("2000", "ml", "L"))
    }

    @Test
    fun customFactorForCountUnits() {
        val factors = mapOf("bottle" to "5")
        assertEquals("10.000000", InventoryUnits.toBaseQuantity("2", "bottle", "piece", factors))
    }

    @Test
    fun signedDeltasMatchMovementTypes() {
        assertEquals("3.000000", InventoryUnits.signedBaseDelta("RECEIPT", "3"))
        assertEquals("-2.000000", InventoryUnits.signedBaseDelta("WASTE", "2"))
        assertEquals("-1.000000", InventoryUnits.signedBaseDelta("ADJUSTMENT", "1", sign = "-"))
    }
}
