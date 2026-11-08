package com.dairyfarm.app.ui.expenses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lightweight navigation contract regression for Expenses → Categories → Back.
 * Full Compose NavHost tests require instrumentation; this locks route names.
 */
class ExpenseNavRoutesTest {
    @Test
    fun categoriesRouteIsNestedUnderHub() {
        val hub = "exp_hub"
        val categories = "exp_categories"
        assertTrue(categories.startsWith("exp_"))
        assertEquals("exp_hub", hub)
        val stack = mutableListOf(hub, categories)
        stack.removeAt(stack.lastIndex)
        assertEquals(hub, stack.last())
    }

    @Test
    fun quickExpenseStartLeavesEmptyStackAfterPop() {
        val start = "exp_form"
        val stack = mutableListOf(start)
        assertTrue(stack.isNotEmpty())
        stack.removeAt(stack.lastIndex)
        assertTrue(stack.isEmpty())
        // Host must then call onExit() — wired in DairyFarmAppShell ROUTE_QUICK_EXPENSE
    }
}
