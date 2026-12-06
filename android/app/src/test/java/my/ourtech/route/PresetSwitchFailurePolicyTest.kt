package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class PresetSwitchFailurePolicyTest {
    @Test fun failedDisconnectKeepsOldTunnelAndRestoresDesiredState() {
        assertEquals(
            PresetSwitchFailureResolution(true, Connection.State.DEGRADED),
            PresetSwitchFailurePolicy.resolve(interfaceUp = true, currentState = Connection.State.DEGRADED)
        )
    }

    @Test fun failedSwitchAfterTunnelWentDownClearsDesiredState() {
        assertEquals(
            PresetSwitchFailureResolution(false, Connection.State.DISCONNECTED),
            PresetSwitchFailurePolicy.resolve(interfaceUp = false, currentState = Connection.State.CONNECTED)
        )
    }
}
