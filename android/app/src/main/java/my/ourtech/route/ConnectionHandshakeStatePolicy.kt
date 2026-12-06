package my.ourtech.route

/** Maps interface and handshake observations to a user-facing tunnel state. */
internal object ConnectionHandshakeStatePolicy {
    fun state(
        interfaceUp: Boolean,
        recentHandshake: Boolean,
        handshakeStartedAtMs: Long,
        nowMs: Long,
        timeoutMs: Long
    ): Connection.State = when {
        !interfaceUp -> Connection.State.DISCONNECTED
        recentHandshake -> Connection.State.CONNECTED
        handshakeStartedAtMs > 0L && nowMs - handshakeStartedAtMs >= timeoutMs -> Connection.State.DEGRADED
        else -> Connection.State.AWAITING_HANDSHAKE
    }
}
