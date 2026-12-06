package my.ourtech.route

/** Bounds automatic tunnel re-establishment while the interface has no peer handshake. */
internal object MissingHandshakeRecoveryPolicy {
    const val MAX_RECOVERIES = 2

    fun shouldRecover(
        state: Connection.State,
        interfaceUp: Boolean,
        hasConfig: Boolean,
        connectionDesired: Boolean,
        automaticReconnect: Boolean,
        operationBusy: Boolean,
        completedRecoveries: Int
    ): Boolean = state == Connection.State.DEGRADED && interfaceUp && hasConfig &&
        connectionDesired && automaticReconnect && !operationBusy &&
        completedRecoveries in 0 until MAX_RECOVERIES
}
