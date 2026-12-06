package my.ourtech.route

/** Retry cadence for transient tunnel recovery. Attempts are bounded and deterministic. */
internal object RecoveryRetryPolicy {
    const val MAX_ATTEMPTS = 4

    fun delayBeforeAttempt(attemptIndex: Int): Long {
        require(attemptIndex in 0 until MAX_ATTEMPTS)
        return if (attemptIndex == 0) 0L else 1_000L shl (attemptIndex - 1)
    }

    fun isCurrent(attemptGeneration: Int, currentGeneration: Int, disconnectRequested: Boolean): Boolean =
        attemptGeneration == currentGeneration && !disconnectRequested
}
