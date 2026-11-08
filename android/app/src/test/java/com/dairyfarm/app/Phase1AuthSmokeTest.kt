package com.dairyfarm.app

import com.dairyfarm.app.ui.auth.OnboardingStep
import com.dairyfarm.app.ui.shell.AppDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1AuthSmokeTest {
    @Test
    fun bottomNavPreserved() {
        assertEquals(
            listOf("milk", "expenses", "home", "cattle", "more"),
            AppDestination.entries.map { it.route },
        )
    }

    @Test
    fun onboardingStepsIncludeSecurityAndComplete() {
        val steps = OnboardingStep.entries.map { it.name }
        assertTrue(steps.contains("Security"))
        assertTrue(steps.contains("Complete"))
        assertTrue(steps.contains("FarmInfo"))
    }

    @Test
    fun apiBaseUrlConfigured() {
        assertTrue(BuildConfig.API_BASE_URL.isNotBlank())
        assertTrue(BuildConfig.API_BASE_URL.endsWith("/"))
    }
}
