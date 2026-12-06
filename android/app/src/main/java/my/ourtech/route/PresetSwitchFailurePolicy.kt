package my.ourtech.route

internal data class PresetSwitchFailureResolution(
    val desiredConnected: Boolean,
    val state: Connection.State
)

/** Reconciles saved reconnect intent with the tunnel state after a failed switch. */
internal object PresetSwitchFailurePolicy {
    fun resolve(interfaceUp: Boolean, currentState: Connection.State): PresetSwitchFailureResolution =
        if (interfaceUp) {
            PresetSwitchFailureResolution(desiredConnected = true, state = currentState)
        } else {
            PresetSwitchFailureResolution(desiredConnected = false, state = Connection.State.DISCONNECTED)
        }
}
