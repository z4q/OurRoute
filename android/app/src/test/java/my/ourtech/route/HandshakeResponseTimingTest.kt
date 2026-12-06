package my.ourtech.route

import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Test

class HandshakeResponseTimingTest {
    @Test fun measuresTimeFromConnectRequestToHandshake() {
        assertEquals(420L, HandshakeResponseTiming.elapsedMs(1_000L, 1_420L))
    }

    @Test fun ignoresMissingOrOlderHandshakeTimestamps() {
        assertNull(HandshakeResponseTiming.elapsedMs(0L, 1_420L))
        assertNull(HandshakeResponseTiming.elapsedMs(1_500L, 1_420L))
    }

}
