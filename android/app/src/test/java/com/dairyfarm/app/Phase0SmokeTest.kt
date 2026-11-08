package com.dairyfarm.app

import com.dairyfarm.app.ui.shell.AppDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase0SmokeTest {
    @Test
    fun bottomNavHasFiveDestinationsInBlueprintOrder() {
        val routes = AppDestination.entries.map { it.route }
        assertEquals(
            listOf("milk", "expenses", "home", "cattle", "more"),
            routes,
        )
    }

    @Test
    fun applicationIdUsesDairyFarmNamespace() {
        assertTrue(BuildConfig.APPLICATION_ID.startsWith("com.dairyfarm.app"))
    }
}
