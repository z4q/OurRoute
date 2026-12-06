package my.ourtech.route

/** Convert cumulative WireGuard byte counters into a non-negative rate estimate. */
object TrafficRate {
    fun bytesPerSecond(current: Long, previous: Long, elapsedMs: Long): Long {
        if (elapsedMs <= 0L || current < previous) return 0L
        return (((current - previous).toDouble() * 1000.0) / elapsedMs.toDouble())
            .coerceAtMost(Long.MAX_VALUE.toDouble()).toLong().coerceAtLeast(0L)
    }
}
