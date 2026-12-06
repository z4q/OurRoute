package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class HandshakeObservationPolicyTest {
    @Test fun failedStatsSamplePreservesLastConfirmedHandshake() {
        assertEquals(
            1_700_000_000_000L,
            HandshakeObservationPolicy.latestHandshake(
                previousMs = 1_700_000_000_000L,
                statsAvailable = false,
                observedMs = 0L
            )
        )
    }

    @Test fun availableSampleUsesItsHandshakeTimestamp() {
        assertEquals(
            1_700_000_001_000L,
            HandshakeObservationPolicy.latestHandshake(
                previousMs = 1_700_000_000_000L,
                statsAvailable = true,
                observedMs = 1_700_000_001_000L
            )
        )
    }

    @Test fun availableSampleWithNoHandshakeDoesNotRetainStaleEvidence() {
        assertEquals(
            0L,
            HandshakeObservationPolicy.latestHandshake(
                previousMs = 1_700_000_000_000L,
                statsAvailable = true,
                observedMs = 0L
            )
        )
    }

    @Test fun invalidNegativeObservationIsClampedToZero() {
        assertEquals(
            0L,
            HandshakeObservationPolicy.latestHandshake(
                previousMs = 0L,
                statsAvailable = true,
                observedMs = -1L
            )
        )
    }
}
