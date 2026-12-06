package my.ourtech.route

/** Preserves the last confirmed handshake only when this stats sample failed. */
internal object HandshakeObservationPolicy {
    fun latestHandshake(previousMs: Long, statsAvailable: Boolean, observedMs: Long): Long =
        if (statsAvailable) observedMs.coerceAtLeast(0L) else previousMs.coerceAtLeast(0L)
}
