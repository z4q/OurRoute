package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class TrafficRateTest {
    @Test fun convertsCounterDeltaToBytesPerSecond() {
        assertEquals(2_000L, TrafficRate.bytesPerSecond(5_000L, 3_000L, 1_000L))
        assertEquals(1_500L, TrafficRate.bytesPerSecond(5_000L, 3_500L, 1_000L))
    }

    @Test fun firstSampleAndCounterResetHaveNoRate() {
        assertEquals(0L, TrafficRate.bytesPerSecond(1_000L, 0L, 0L))
        assertEquals(0L, TrafficRate.bytesPerSecond(10L, 100L, 1_000L))
    }

    @Test fun largeCounterDeltaDoesNotOverflowToNegative() {
        assertEquals(Long.MAX_VALUE, TrafficRate.bytesPerSecond(Long.MAX_VALUE, 0L, 1L))
    }
}
