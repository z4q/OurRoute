package my.ourtech.route

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDataResetCoordinatorTest {
    @Test
    fun doesNotEraseLocalDataWhenTunnelShutdownIsNotConfirmed() = runBlocking {
        var erased = false

        val completed = LocalDataResetCoordinator.run(
            disconnectTunnel = { false },
            eraseLocalData = { erased = true }
        )

        assertEquals(LocalDataResetCoordinator.Result.DISCONNECT_NOT_CONFIRMED, completed)
        assertFalse(erased)
    }

    @Test
    fun erasesLocalDataOnlyAfterTunnelShutdownIsConfirmed() = runBlocking {
        var erased = false

        val completed = LocalDataResetCoordinator.run(
            disconnectTunnel = { true },
            eraseLocalData = { erased = true }
        )

        assertEquals(LocalDataResetCoordinator.Result.COMPLETED, completed)
        assertTrue(erased)
    }

    @Test
    fun reportsCleanupFailureSeparatelyFromDisconnectFailure() = runBlocking {
        val result = LocalDataResetCoordinator.run(
            disconnectTunnel = { true },
            eraseLocalData = { error("storage unavailable") }
        )

        assertEquals(LocalDataResetCoordinator.Result.ERASURE_FAILED, result)
    }

    @Test
    fun clearsTransientConnectionStatisticsAndDeferredActionsAfterReset() {
        Connection.connected = true
        Connection.busy = true
        Connection.message = "stale connection message"
        Connection.activeProfileId = "profile-id"
        Connection.pendingProfile = "[Interface]\nPrivateKey=test-only"
        Connection.pendingApps = setOf("com.example.game")
        Connection.pendingLaunchPackage = "com.example.game"
        Connection.pendingRoutingMode = ApplicationRoutingMode.EXCLUDE_SELECTED
        Connection.state = Connection.State.CONNECTED
        Connection.wasInterruptedUnexpectedly = true
        Connection.recentHandshake = true
        Connection.handshakeStartedAtMs = 100L
        Connection.latestHandshakeAtMs = 110L
        Connection.firstHandshakeResponseMs = 10L
        Connection.receivedBytes = 20L
        Connection.sentBytes = 30L
        Connection.downloadBytesPerSecond = 40L
        Connection.uploadBytesPerSecond = 50L
        Connection.tunnelStartedAtMs = 60L
        Connection.launchAfterHandshake = "com.example.game"
        Connection.showOpenAppsAfterHandshake = true
        Connection.showOpenApps = true
        Connection.disconnectRequested = true
        Connection.networkMonitoringAvailable = true
        Connection.localDataResetInProgress = true

        Connection.clearMemoryAfterLocalDataReset()

        assertFalse(Connection.connected)
        assertFalse(Connection.busy)
        assertEquals(null, Connection.message)
        assertEquals(null, Connection.activeProfileId)
        assertEquals(null, Connection.pendingProfile)
        assertEquals(emptySet<String>(), Connection.pendingApps)
        assertEquals(null, Connection.pendingLaunchPackage)
        assertEquals(ApplicationRoutingMode.INCLUDE_SELECTED, Connection.pendingRoutingMode)
        assertEquals(Connection.State.DISCONNECTED, Connection.state)
        assertFalse(Connection.wasInterruptedUnexpectedly)
        assertFalse(Connection.recentHandshake)
        assertEquals(0L, Connection.handshakeStartedAtMs)
        assertEquals(0L, Connection.latestHandshakeAtMs)
        assertEquals(null, Connection.firstHandshakeResponseMs)
        assertEquals(0L, Connection.receivedBytes)
        assertEquals(0L, Connection.sentBytes)
        assertEquals(0L, Connection.downloadBytesPerSecond)
        assertEquals(0L, Connection.uploadBytesPerSecond)
        assertEquals(0L, Connection.tunnelStartedAtMs)
        assertEquals(null, Connection.launchAfterHandshake)
        assertFalse(Connection.showOpenAppsAfterHandshake)
        assertFalse(Connection.showOpenApps)
        assertFalse(Connection.disconnectRequested)
        assertEquals(null, Connection.networkMonitoringAvailable)
        assertFalse(Connection.localDataResetInProgress)
    }
}
