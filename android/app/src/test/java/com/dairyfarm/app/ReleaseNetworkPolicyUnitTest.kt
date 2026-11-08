package com.dairyfarm.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Host-side guardrails for release packaging policy (no device required).
 */
class ReleaseNetworkPolicyUnitTest {
    @Test
    fun releaseNetworkSecurityConfigDisallowsCleartext() {
        val path = File("../app/src/release/res/xml/network_security_config.xml")
            .takeIf { it.exists() }
            ?: File("src/release/res/xml/network_security_config.xml")
        assertTrue("Missing release network_security_config at ${path.absolutePath}", path.exists())
        val xml = path.readText()
        assertTrue(xml.contains("cleartextTrafficPermitted=\"false\""))
        assertFalse(xml.contains("cleartextTrafficPermitted=\"true\""))
    }

    @Test
    fun debugNetworkSecurityConfigMayAllowCleartext() {
        val path = File("src/debug/res/xml/network_security_config.xml")
        assertTrue(path.exists())
        val xml = path.readText()
        assertTrue(
            "Debug builds are expected to permit cleartext for emulator/LAN",
            xml.contains("cleartextTrafficPermitted=\"true\""),
        )
    }
}
