package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultNetworkObservationPolicyTest {
    @Test fun initialDefaultNetworkDoesNotTriggerRecovery() {
        val update = DefaultNetworkObservationPolicy.onAvailable(DefaultNetworkObservationState(), 10L)

        assertEquals(DefaultNetworkObservationState(handle = 10L), update.state)
        assertFalse(update.shouldRebindTunnel)
    }

    @Test fun replacementNetworkTriggersRecoveryBeforeOldNetworkLossArrives() {
        val oldNetwork = DefaultNetworkObservationState(handle = 10L)
        val replacement = DefaultNetworkObservationPolicy.onAvailable(oldNetwork, 20L)

        assertEquals(DefaultNetworkObservationState(handle = 20L), replacement.state)
        assertTrue(replacement.shouldRebindTunnel)
        val staleLoss = DefaultNetworkObservationPolicy.onLost(replacement.state, 10L)
        assertEquals(replacement.state, staleLoss.state)
        assertFalse(staleLoss.currentDefaultWasLost)
    }

    @Test fun lossThenAvailableNetworkTriggersRecovery() {
        val lost = DefaultNetworkObservationPolicy.onLost(DefaultNetworkObservationState(handle = 10L), 10L)

        assertTrue(lost.currentDefaultWasLost)
        assertNullHandle(lost.state)
        val restored = DefaultNetworkObservationPolicy.onAvailable(lost.state, 20L)
        assertEquals(DefaultNetworkObservationState(handle = 20L), restored.state)
        assertTrue(restored.shouldRebindTunnel)
    }

    @Test fun unrelatedNetworkLossDoesNotClearCurrentDefault() {
        val current = DefaultNetworkObservationState(handle = 20L)
        val update = DefaultNetworkObservationPolicy.onLost(current, 10L)

        assertEquals(current, update.state)
        assertFalse(update.currentDefaultWasLost)
        assertFalse(update.shouldRebindTunnel)
    }

    @Test fun repeatedAvailabilityForSameNetworkDoesNotTriggerRecovery() {
        val state = DefaultNetworkObservationState(handle = 20L)
        val update = DefaultNetworkObservationPolicy.onAvailable(state, 20L)

        assertEquals(state, update.state)
        assertFalse(update.shouldRebindTunnel)
    }

    private fun assertNullHandle(state: DefaultNetworkObservationState) {
        assertEquals(null, state.handle)
        assertTrue(state.currentDefaultWasLost)
    }
}
