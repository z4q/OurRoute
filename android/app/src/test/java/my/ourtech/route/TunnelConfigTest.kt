package my.ourtech.route

import org.junit.Assert.assertThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelConfigTest {
    private val profile = """
        [Interface]
        PrivateKey = AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA=8=
        Address = 10.88.0.2/32
        DNS = 1.1.1.1
        [Peer]
        PublicKey = ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=
        Endpoint = 192.0.2.1:51820
        AllowedIPs = 0.0.0.0/0
    """.trimIndent()

    @Test fun selectedPackagesAreTheOnlyIncludedApps() {
        val config = TunnelConfig.forApps(profile, setOf("com.android.chrome", "com.example.game"))
        assertEquals(setOf("com.android.chrome", "com.example.game"), config.`interface`.includedApplications)
        assertTrue(config.`interface`.excludedApplications.isEmpty())
    }

    @Test fun excludedRoutingLeavesOnlyExplicitlyExcludedPackagesOutsideTheVpn() {
        val config = TunnelConfig.forRoutingMode(profile, setOf("com.example.local"), ApplicationRoutingMode.EXCLUDE_SELECTED)
        assertEquals(setOf("com.example.local"), config.`interface`.excludedApplications)
        assertTrue(config.`interface`.includedApplications.isEmpty())
    }

    @Test fun allAppsRoutingRemovesAppFiltersOnlyWhenModeIsExplicit() {
        val config = TunnelConfig.forRoutingMode(profile, emptySet(), ApplicationRoutingMode.ALL_APPS)
        assertTrue(config.`interface`.includedApplications.isEmpty())
        assertTrue(config.`interface`.excludedApplications.isEmpty())
    }

    @Test fun emptyIncludeSelectionStillFailsClosed() {
        assertThrows(IllegalArgumentException::class.java) {
            TunnelConfig.forRoutingMode(profile, emptySet(), ApplicationRoutingMode.INCLUDE_SELECTED)
        }
    }

    @Test fun profileWithoutPeerIsRejectedAtImport() {
        val noPeer = profile.substringBefore("[Peer]")
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.validateProfile(noPeer) }
    }

    @Test fun partialIpv4RoutesAreRejected() {
        val partial = profile.replace("0.0.0.0/0", "10.0.0.0/8")
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.validateProfile(partial) }
    }

    @Test fun ipv6AddressNeedsIpv6DefaultRoute() {
        val dual = profile.replace("Address = 10.88.0.2/32", "Address = 10.88.0.2/32, fd00::2/128")
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.validateProfile(dual) }
        val complete = dual.replace("AllowedIPs = 0.0.0.0/0", "AllowedIPs = 0.0.0.0/0, ::/0")
        assertEquals(1, TunnelConfig.validateProfile(complete).peers.size)
    }

    @Test fun dnsOfAnotherFamilyRequiresItsDefaultRoute() {
        val mixed = profile.replace("DNS = 1.1.1.1", "DNS = 2606:4700:4700::1111")
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.validateProfile(mixed) }
    }

    @Test fun missingDnsIsRejectedInsteadOfFallingBackSilently() {
        val noDns = profile.replace("DNS = 1.1.1.1\n", "")
        assertThrows(TunnelConfig.MissingDns::class.java) { TunnelConfig.validateProfile(noDns) }
        val updated = TunnelConfig.withDns(noDns, "1.1.1.1")
        assertEquals("1.1.1.1", TunnelConfig.validateProfile(updated).`interface`.dnsServers.single().hostAddress)
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.withDns(noDns, "bad.example") }
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.withDns(noDns, "1.1.1.1\nExcludedApplications = com.example.game") }
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.withDns(noDns, "2606:4700:4700::1111") }
    }

    @Test fun partialRouteInAnotherFamilyIsRejected() {
        val mixed = profile.replace("AllowedIPs = 0.0.0.0/0", "AllowedIPs = 0.0.0.0/0, 2001:db8::/32")
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.validateProfile(mixed) }
    }

    @Test fun multiplePeersAreAllowedWhenEnabledFamiliesHaveDefaultRoutes() {
        val peer = profile.substringAfter("[Peer]")
            .replace("ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=", "JCEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=")
            .replace("AllowedIPs = 0.0.0.0/0", "AllowedIPs = 10.0.0.0/8")
        val two = profile + "\n[Peer]" + peer
        assertEquals(2, TunnelConfig.forApps(two, setOf("com.example.game")).peers.size)
        val unsafe = two.replace("AllowedIPs = 10.0.0.0/8", "AllowedIPs = 2001:db8::/32")
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.validateProfile(unsafe) }
        val safe = unsafe.replace("AllowedIPs = 2001:db8::/32", "AllowedIPs = ::/0")
        assertEquals(2, TunnelConfig.validateProfile(safe).peers.size)
    }

    @Test fun missingTunnelAddressIsRejected() {
        val noAddress = profile.replace("Address = 10.88.0.2/32\n", "")
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.validateProfile(noAddress) }
    }

    @Test fun importedProfileWithAppRulesIsRejectedAtImport() {
        val unsafe = profile.replace("[Interface]", "[Interface]\nIncludedApplications = com.example.app")
        assertThrows(TunnelConfig.UnsupportedProfile::class.java) { TunnelConfig.validateProfile(unsafe) }
    }

    @Test fun profileCannotOverrideTheSelection() {
        val withOverride = profile.replace("[Interface]", "[Interface]\nExcludedApplications = com.example.app")
        assertThrows(IllegalArgumentException::class.java) { TunnelConfig.forApps(withOverride, setOf("com.android.chrome")) }
    }

    @Test fun emptySelectionCannotRouteEveryApp() {
        assertThrows(IllegalArgumentException::class.java) { TunnelConfig.forApps("", emptySet()) }
    }
    @Test fun malformedPackageCannotBecomeAConfigDirective() {
        assertThrows(IllegalArgumentException::class.java) { TunnelConfig.forApps("", setOf("com.app\nExcludedApplications = other")) }
    }
}
