package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkTypeLabelTest {
    @Test fun reportsUnavailableWhenNoActiveNetworkExists() {
        assertEquals(NetworkTypeLabel.Kind.UNAVAILABLE, NetworkTypeLabel.classify(
            available = false, isVpn = false, wifi = false, cellular = false, ethernet = false, bluetooth = false
        ))
    }

    @Test fun reportsVpnUnderlayWhenAndroidProvidesIt() {
        assertEquals(NetworkTypeLabel.Kind.VPN_UNDERLAY, NetworkTypeLabel.classify(
            isVpn = true, wifi = false, cellular = false, ethernet = false, bluetooth = false,
            vpnUnderlayAvailable = true
        ))
    }

    @Test fun doesNotCallVpnTransportTheUnderlyingNetwork() {
        assertEquals(NetworkTypeLabel.Kind.VPN_UNDERLAY_UNAVAILABLE, NetworkTypeLabel.classify(
            isVpn = true, wifi = false, cellular = false, ethernet = false, bluetooth = false
        ))
    }

    @Test fun reportsPhysicalTransportWhenNoVpnIsActive() {
        assertEquals(NetworkTypeLabel.Kind.CELLULAR, NetworkTypeLabel.classify(
            isVpn = false, wifi = false, cellular = true, ethernet = false, bluetooth = false
        ))
    }
}
