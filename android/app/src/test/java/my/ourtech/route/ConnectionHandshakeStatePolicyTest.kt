package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionHandshakeStatePolicyTest {
    @Test fun downInterfaceIsDisconnectedEvenWhenPriorHandshakeWasRecent() {
        assertEquals(
            Connection.State.DISCONNECTED,
            ConnectionHandshakeStatePolicy.state(
                interfaceUp = false,
                recentHandshake = true,
                handshakeStartedAtMs = 1_000L,
                nowMs = 2_000L,
                timeoutMs = 15_000L
            )
        )
    }

    @Test fun activeInterfaceWaitsForFirstHandshakeUntilTimeout() {
        assertEquals(
            Connection.State.AWAITING_HANDSHAKE,
            ConnectionHandshakeStatePolicy.state(
                interfaceUp = true,
                recentHandshake = false,
                handshakeStartedAtMs = 1_000L,
                nowMs = 15_999L,
                timeoutMs = 15_000L
            )
        )
    }

    @Test fun activeInterfaceBecomesDegradedAtTimeoutBoundary() {
        assertEquals(
            Connection.State.DEGRADED,
            ConnectionHandshakeStatePolicy.state(
                interfaceUp = true,
                recentHandshake = false,
                handshakeStartedAtMs = 1_000L,
                nowMs = 16_000L,
                timeoutMs = 15_000L
            )
        )
    }

    @Test fun recentHandshakeMarksInterfaceConnectedEvenAfterLongAttemptAge() {
        assertEquals(
            Connection.State.CONNECTED,
            ConnectionHandshakeStatePolicy.state(
                interfaceUp = true,
                recentHandshake = true,
                handshakeStartedAtMs = 1_000L,
                nowMs = 120_000L,
                timeoutMs = 15_000L
            )
        )
    }

    @Test fun noAttemptTimestampRemainsAwaitingRatherThanImmediatelyDegraded() {
        assertEquals(
            Connection.State.AWAITING_HANDSHAKE,
            ConnectionHandshakeStatePolicy.state(
                interfaceUp = true,
                recentHandshake = false,
                handshakeStartedAtMs = 0L,
                nowMs = 120_000L,
                timeoutMs = 15_000L
            )
        )
    }
}
