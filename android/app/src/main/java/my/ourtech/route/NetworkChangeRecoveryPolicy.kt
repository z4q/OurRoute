package my.ourtech.route

internal enum class NetworkChangeRecoveryAction {
    IGNORE,
    ENFORCE_TERMS,
    REBIND_TUNNEL
}

/** Decides whether an active tunnel should be restarted after an underlay change. */
internal object NetworkChangeRecoveryPolicy {
    fun action(
        termsAccepted: Boolean,
        tunnelUp: Boolean,
        hasConfig: Boolean,
        connectionDesired: Boolean,
        automaticReconnect: Boolean,
        operationBusy: Boolean = false
    ): NetworkChangeRecoveryAction = when {
        !termsAccepted -> NetworkChangeRecoveryAction.ENFORCE_TERMS
        operationBusy || !tunnelUp || !hasConfig || !connectionDesired || !automaticReconnect -> NetworkChangeRecoveryAction.IGNORE
        else -> NetworkChangeRecoveryAction.REBIND_TUNNEL
    }

    fun sessionStartedAtAfterDown(previousStartedAtMs: Long, isNetworkRebind: Boolean): Long =
        if (isNetworkRebind) previousStartedAtMs else 0L
}
