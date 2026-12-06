package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkChangeRecoveryPolicyTest {
    @Test fun unacceptedTermsAlwaysTakePriority() {
        assertEquals(
            NetworkChangeRecoveryAction.ENFORCE_TERMS,
            NetworkChangeRecoveryPolicy.action(false, true, true, true, true)
        )
    }

    @Test fun inactiveOrUnrestorableTunnelIsIgnored() {
        assertEquals(NetworkChangeRecoveryAction.IGNORE, NetworkChangeRecoveryPolicy.action(true, false, true, true, true))
        assertEquals(NetworkChangeRecoveryAction.IGNORE, NetworkChangeRecoveryPolicy.action(true, true, false, true, true))
        assertEquals(NetworkChangeRecoveryAction.IGNORE, NetworkChangeRecoveryPolicy.action(true, true, true, false, true))
    }

    @Test fun disabledAutomaticReconnectDoesNotRebindAnActiveTunnel() {
        assertEquals(NetworkChangeRecoveryAction.IGNORE, NetworkChangeRecoveryPolicy.action(true, true, true, true, false))
    }

    @Test fun aConcurrentOperationPreventsStartingNetworkRecovery() {
        assertEquals(NetworkChangeRecoveryAction.IGNORE, NetworkChangeRecoveryPolicy.action(true, true, true, true, true, operationBusy = true))
    }

    @Test fun activeDesiredTunnelRebindsAfterNetworkChange() {
        assertEquals(NetworkChangeRecoveryAction.REBIND_TUNNEL, NetworkChangeRecoveryPolicy.action(true, true, true, true, true))
    }

    @Test fun networkRebindPreservesSessionStartWhileRealDisconnectResetsIt() {
        assertEquals(1_000L, NetworkChangeRecoveryPolicy.sessionStartedAtAfterDown(1_000L, isNetworkRebind = true))
        assertEquals(0L, NetworkChangeRecoveryPolicy.sessionStartedAtAfterDown(1_000L, isNetworkRebind = false))
    }
}
