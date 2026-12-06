package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApplicationRoutingPolicyTest {
    private val installed = setOf("com.example.game", "com.example.chat", "com.example.music")

    @Test fun broadRoutingModesRequireExplicitConfirmation() {
        assertFalse(ApplicationRoutingPolicy.requiresBroadRoutingConfirmation(ApplicationRoutingMode.INCLUDE_SELECTED))
        assertTrue(ApplicationRoutingPolicy.requiresBroadRoutingConfirmation(ApplicationRoutingMode.EXCLUDE_SELECTED))
        assertTrue(ApplicationRoutingPolicy.requiresBroadRoutingConfirmation(ApplicationRoutingMode.ALL_APPS))
    }

    @Test fun includeModeRoutesOnlyTheSelectedInstalledPackages() {
        val selected = setOf("com.example.game", "com.missing.app")
        assertEquals(
            setOf("com.example.game"),
            ApplicationRoutingPolicy.routedPackages(installed, selected, ApplicationRoutingMode.INCLUDE_SELECTED)
        )
        assertTrue(ApplicationRoutingPolicy.isRouted("com.example.game", selected, ApplicationRoutingMode.INCLUDE_SELECTED))
        assertFalse(ApplicationRoutingPolicy.isRouted("com.example.chat", selected, ApplicationRoutingMode.INCLUDE_SELECTED))
    }

    @Test fun excludeModeNeverOffersAnExcludedPackageAsATunnelLaunchTarget() {
        val excluded = setOf("com.example.game")
        assertEquals(
            installed - excluded,
            ApplicationRoutingPolicy.routedPackages(installed, excluded, ApplicationRoutingMode.EXCLUDE_SELECTED)
        )
        assertFalse(ApplicationRoutingPolicy.isRouted("com.example.game", excluded, ApplicationRoutingMode.EXCLUDE_SELECTED))
        assertTrue(ApplicationRoutingPolicy.isRouted("com.example.chat", excluded, ApplicationRoutingMode.EXCLUDE_SELECTED))
    }

    @Test fun allAppsModeRoutesEveryInstalledPackageRegardlessOfStoredSelection() {
        assertEquals(
            installed,
            ApplicationRoutingPolicy.routedPackages(installed, emptySet(), ApplicationRoutingMode.ALL_APPS)
        )
        assertTrue(ApplicationRoutingPolicy.isRouted("com.example.game", emptySet(), ApplicationRoutingMode.ALL_APPS))
    }
}
