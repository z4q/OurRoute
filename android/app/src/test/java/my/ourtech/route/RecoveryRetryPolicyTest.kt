package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryRetryPolicyTest {
    @Test fun retryScheduleStartsImmediatelyThenDoublesAndStopsAfterFourAttempts() {
        assertEquals(4, RecoveryRetryPolicy.MAX_ATTEMPTS)
        assertEquals(listOf(0L, 1_000L, 2_000L, 4_000L), (0 until RecoveryRetryPolicy.MAX_ATTEMPTS).map(RecoveryRetryPolicy::delayBeforeAttempt))
    }

    @Test fun invalidatedOrUserDisconnectedRecoveryCannotContinue() {
        assertTrue(RecoveryRetryPolicy.isCurrent(7, 7, disconnectRequested = false))
        assertFalse(RecoveryRetryPolicy.isCurrent(6, 7, disconnectRequested = false))
        assertFalse(RecoveryRetryPolicy.isCurrent(7, 7, disconnectRequested = true))
    }

    @Test(expected = IllegalArgumentException::class)
    fun retryScheduleRejectsAnOutOfRangeAttempt() {
        RecoveryRetryPolicy.delayBeforeAttempt(RecoveryRetryPolicy.MAX_ATTEMPTS)
    }
}
