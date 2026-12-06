package my.ourtech.route

/** A quiet but healthy WireGuard peer may wait for keepalive or app traffic. */
internal object HandshakeFreshnessPolicy {
    const val RECENT_WINDOW_MS = 180_000L

    fun isRecent(latestHandshakeAtMs: Long, nowMs: Long): Boolean =
        latestHandshakeAtMs > 0L && nowMs - latestHandshakeAtMs < RECENT_WINDOW_MS
}
