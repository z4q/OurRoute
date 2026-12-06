package my.ourtech.route

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandshakeFreshnessPolicyTest {
    @Test
    fun noHandshakeIsNotRecent() {
        assertFalse(HandshakeFreshnessPolicy.isRecent(0L, 10_000L))
    }

    @Test
    fun handshakeRemainsRecentInsideTheThreeMinuteWindow() {
        assertTrue(HandshakeFreshnessPolicy.isRecent(1_000L, 180_999L))
    }

    @Test
    fun handshakeAtThreeMinuteBoundaryIsStale() {
        assertFalse(HandshakeFreshnessPolicy.isRecent(1_000L, 181_000L))
    }

    @Test
    fun futureTimestampRetainsExistingFreshnessBehavior() {
        assertTrue(HandshakeFreshnessPolicy.isRecent(20_000L, 10_000L))
    }
}
