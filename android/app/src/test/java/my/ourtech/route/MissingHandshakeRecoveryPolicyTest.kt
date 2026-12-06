package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissingHandshakeRecoveryPolicyTest {
    private fun shouldRecover(
        state: Connection.State = Connection.State.DEGRADED,
        interfaceUp: Boolean = true,
        hasConfig: Boolean = true,
        desired: Boolean = true,
        automaticReconnect: Boolean = true,
        busy: Boolean = false,
        attempts: Int = 0
    ) = MissingHandshakeRecoveryPolicy.shouldRecover(
        state, interfaceUp, hasConfig, desired, automaticReconnect, busy, attempts
    )

    @Test
    fun onlyRetriesAnActiveDegradedConnectionWhenAutomaticRecoveryIsEnabled() {
        assertTrue(shouldRecover())
        assertFalse(shouldRecover(state = Connection.State.CONNECTED))
        assertFalse(shouldRecover(interfaceUp = false))
        assertFalse(shouldRecover(hasConfig = false))
        assertFalse(shouldRecover(desired = false))
        assertFalse(shouldRecover(automaticReconnect = false))
        assertFalse(shouldRecover(busy = true))
    }

    @Test
    fun retriesAreBoundedToTwoTunnelReestablishments() {
        assertEquals(2, MissingHandshakeRecoveryPolicy.MAX_RECOVERIES)
        assertTrue(shouldRecover(attempts = 0))
        assertTrue(shouldRecover(attempts = 1))
        assertFalse(shouldRecover(attempts = 2))
        assertFalse(shouldRecover(attempts = 3))
    }
}
