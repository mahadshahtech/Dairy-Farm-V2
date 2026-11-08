package com.dairyfarm.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device/emulator smoke for release-critical configuration.
 * Does not exercise live API (requires operator HTTPS staging).
 */
@RunWith(AndroidJUnit4::class)
class ReleaseConfigInstrumentedTest {
    @Test
    fun applicationIdIsDairyFarmFamily() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(
            "Unexpected applicationId: ${ctx.packageName}",
            ctx.packageName == "com.dairyfarm.app" || ctx.packageName == "com.dairyfarm.app.debug",
        )
    }

    @Test
    fun apiBaseUrlIsHttpsOnly() {
        val url = BuildConfig.API_BASE_URL
        assertTrue("API_BASE_URL must be HTTPS: $url", url.startsWith("https://"))
        assertFalse("API_BASE_URL must not use emulator HTTP", url.contains("10.0.2.2"))
        assertFalse("API_BASE_URL must not use cleartext scheme", url.startsWith("http://"))
    }
}
