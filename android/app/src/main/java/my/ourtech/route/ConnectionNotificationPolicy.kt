package my.ourtech.route

/** Localized foreground-notification message for the app's observed tunnel state. */
internal object ConnectionNotificationPolicy {
    fun messageResource(state: Connection.State): Int = when (state) {
        Connection.State.DISCONNECTED -> R.string.notification_status_disconnected
        Connection.State.CONNECTING -> R.string.notification_status_connecting
        Connection.State.AWAITING_HANDSHAKE -> R.string.notification_status_waiting_handshake
        Connection.State.CONNECTED -> R.string.notification_status_connected
        Connection.State.DEGRADED -> R.string.notification_status_degraded
        Connection.State.RECONNECTING -> R.string.notification_status_reconnecting
        Connection.State.INTERRUPTED -> R.string.notification_status_interrupted
        Connection.State.CONNECTION_FAILED -> R.string.notification_status_failed
    }
}
