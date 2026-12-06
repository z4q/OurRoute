package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticAppNetworkPathPolicyTest {
    @Test fun classifiesTheDefaultNetworkAssignedToOurRoute() {
        assertEquals(
            DiagnosticAppNetworkPath.VPN,
            DiagnosticAppNetworkPathPolicy.classify(activeNetworkAvailable = true, vpnTransport = true)
        )
        assertEquals(
            DiagnosticAppNetworkPath.DIRECT,
            DiagnosticAppNetworkPathPolicy.classify(activeNetworkAvailable = true, vpnTransport = false)
        )
        assertEquals(
            DiagnosticAppNetworkPath.NO_NETWORK,
            DiagnosticAppNetworkPathPolicy.classify(activeNetworkAvailable = false, vpnTransport = null)
        )
        assertEquals(
            DiagnosticAppNetworkPath.UNKNOWN,
            DiagnosticAppNetworkPathPolicy.classify(activeNetworkAvailable = true, vpnTransport = null)
        )
    }
}
