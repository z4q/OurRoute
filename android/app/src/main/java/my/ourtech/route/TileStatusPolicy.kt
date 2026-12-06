package my.ourtech.route

/** Resolves the Quick Settings subtitle from consent gates and observed VPN state. */
internal object TileStatusPolicy {
    fun messageResource(
        appLockEnabled: Boolean,
        connected: Boolean,
        recentHandshake: Boolean,
        busy: Boolean,
        termsAccepted: Boolean,
        appInventoryConsentAccepted: Boolean,
        state: Connection.State
    ): Int = when {
        appLockEnabled && !connected -> R.string.tile_unlock
        !termsAccepted -> R.string.tile_review_terms
        !appInventoryConsentAccepted -> R.string.tile_review_app_access
        busy -> R.string.tile_working
        state == Connection.State.RECONNECTING -> R.string.tile_reconnecting
        state == Connection.State.INTERRUPTED -> R.string.tile_interrupted
        state == Connection.State.CONNECTION_FAILED -> R.string.tile_connection_failed
        connected && recentHandshake -> R.string.tile_connected
        connected && state == Connection.State.DEGRADED -> R.string.tile_degraded
        connected && state == Connection.State.AWAITING_HANDSHAKE -> R.string.tile_awaiting_handshake
        connected -> R.string.tile_tunnel_active
        state == Connection.State.CONNECTING -> R.string.tile_working
        else -> R.string.tile_disconnected
    }
}
