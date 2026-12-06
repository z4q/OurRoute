package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionNotificationPolicyTest {
    @Test fun eachConnectionStateHasAnAccurateNotificationMessage() {
        assertEquals(R.string.notification_status_disconnected, ConnectionNotificationPolicy.messageResource(Connection.State.DISCONNECTED))
        assertEquals(R.string.notification_status_connecting, ConnectionNotificationPolicy.messageResource(Connection.State.CONNECTING))
        assertEquals(R.string.notification_status_waiting_handshake, ConnectionNotificationPolicy.messageResource(Connection.State.AWAITING_HANDSHAKE))
        assertEquals(R.string.notification_status_connected, ConnectionNotificationPolicy.messageResource(Connection.State.CONNECTED))
        assertEquals(R.string.notification_status_degraded, ConnectionNotificationPolicy.messageResource(Connection.State.DEGRADED))
        assertEquals(R.string.notification_status_reconnecting, ConnectionNotificationPolicy.messageResource(Connection.State.RECONNECTING))
        assertEquals(R.string.notification_status_interrupted, ConnectionNotificationPolicy.messageResource(Connection.State.INTERRUPTED))
        assertEquals(R.string.notification_status_failed, ConnectionNotificationPolicy.messageResource(Connection.State.CONNECTION_FAILED))
    }
}
