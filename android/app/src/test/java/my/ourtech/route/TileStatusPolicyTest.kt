package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class TileStatusPolicyTest {
    private fun status(
        appLockEnabled: Boolean = false,
        connected: Boolean = false,
        recentHandshake: Boolean = false,
        busy: Boolean = false,
        termsAccepted: Boolean = true,
        appInventoryConsentAccepted: Boolean = true,
        state: Connection.State = Connection.State.DISCONNECTED
    ) = TileStatusPolicy.messageResource(
        appLockEnabled, connected, recentHandshake, busy,
        termsAccepted, appInventoryConsentAccepted, state
    )

    @Test fun lockTakesPriorityWhenDisconnected() {
        assertEquals(R.string.tile_unlock, status(appLockEnabled = true))
    }

    @Test fun currentTermsGateTakesPriorityOverAppInventoryGate() {
        assertEquals(R.string.tile_review_terms, status(termsAccepted = false, appInventoryConsentAccepted = false))
    }

    @Test fun appInventoryGateIsReported() {
        assertEquals(R.string.tile_review_app_access, status(appInventoryConsentAccepted = false))
    }

    @Test fun busyOperationIsReported() {
        assertEquals(R.string.tile_working, status(busy = true, state = Connection.State.CONNECTING))
    }

    @Test fun recentHandshakeReportsConnected() {
        assertEquals(R.string.tile_connected, status(connected = true, recentHandshake = true, state = Connection.State.CONNECTED))
    }

    @Test fun activeInterfaceWithoutFirstHandshakeReportsWaiting() {
        assertEquals(R.string.tile_awaiting_handshake, status(connected = true, state = Connection.State.AWAITING_HANDSHAKE))
    }

    @Test fun activeInterfaceWithStaleHandshakeReportsDegraded() {
        assertEquals(R.string.tile_degraded, status(connected = true, state = Connection.State.DEGRADED))
    }

    @Test fun reconnectingIsReportedEvenWhenTheOldInterfaceIsStillUp() {
        assertEquals(R.string.tile_reconnecting, status(connected = true, state = Connection.State.RECONNECTING))
    }

    @Test fun disconnectedFailureAndInterruptionRemainVisible() {
        assertEquals(R.string.tile_connection_failed, status(state = Connection.State.CONNECTION_FAILED))
        assertEquals(R.string.tile_interrupted, status(state = Connection.State.INTERRUPTED))
        assertEquals(R.string.tile_reconnecting, status(state = Connection.State.RECONNECTING))
        assertEquals(R.string.tile_disconnected, status())
    }
}
