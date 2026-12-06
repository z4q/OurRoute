package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionMessagesTest {
    @Test
    fun verifiedRecoveryReplacesTheStaleDisconnectedWarning() {
        assertEquals(R.string.connection_recovered, ConnectionMessages.afterVerifiedRecovery(true))
        assertNull(ConnectionMessages.afterVerifiedRecovery(false))
    }

    @Test
    fun unrelatedNoticesArePreserved() {
        assertNull(ConnectionMessages.afterVerifiedRecovery(false))
    }
}
