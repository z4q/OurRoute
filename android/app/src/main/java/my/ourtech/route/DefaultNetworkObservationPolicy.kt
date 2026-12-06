package my.ourtech.route

/** Tracks default-network callback order so stale loss events cannot hide a handover. */
internal data class DefaultNetworkObservationState(
    val handle: Long? = null,
    val currentDefaultWasLost: Boolean = false
)

internal data class DefaultNetworkObservationUpdate(
    val state: DefaultNetworkObservationState,
    val currentDefaultWasLost: Boolean = false,
    val shouldRebindTunnel: Boolean = false
)

internal object DefaultNetworkObservationPolicy {
    fun onAvailable(state: DefaultNetworkObservationState, handle: Long): DefaultNetworkObservationUpdate {
        val changedWhileObserved = state.handle != null && state.handle != handle
        return DefaultNetworkObservationUpdate(
            state = DefaultNetworkObservationState(handle = handle),
            shouldRebindTunnel = state.currentDefaultWasLost || changedWhileObserved
        )
    }

    fun onLost(state: DefaultNetworkObservationState, handle: Long): DefaultNetworkObservationUpdate =
        if (state.handle == handle) {
            DefaultNetworkObservationUpdate(
                state = DefaultNetworkObservationState(currentDefaultWasLost = true),
                currentDefaultWasLost = true
            )
        } else {
            // Network callbacks can report loss for the old network after the
            // new default has already become available. Ignore that stale event.
            DefaultNetworkObservationUpdate(state = state)
        }
}
