package my.ourtech.route

import android.content.ComponentName
import android.content.Intent
import android.app.PendingIntent
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.edit
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Quick Settings shortcut for the saved profile and current app selection. */
class OurRouteTileService : TileService() {
    companion object {
        fun refresh(context: android.content.Context) {
            runCatching { requestListeningState(context, ComponentName(context, OurRouteTileService::class.java)) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        val binder = super.onBind(intent)
        restoreDesiredConnectionIfNeeded()
        return binder
    }

    override fun onStartListening() {
        super.onStartListening()
        restoreDesiredConnectionIfNeeded()
        updateTileState()
    }

    private fun restoreDesiredConnectionIfNeeded() {
        if (!TermsAcceptanceStore.from(applicationContext).hasAcceptedCurrentVersion()) {
            Connection.enforceTermsAcceptance(applicationContext)
            updateTileState()
            return
        }
        val desired = getSharedPreferences("connection", MODE_PRIVATE).getBoolean("desired_connected", false)
        if (desired && !Connection.busy && !Connection.connected) {
            Connection.restoreDesiredConnection(applicationContext)
        }
    }

    override fun onClick() {
        super.onClick()
        if (Connection.busy) return
        if (Connection.connected) disconnectFromTile() else connectFromTile()
    }

    private fun updateTileState() {
        qsTile?.let { tile ->
            val status = TileStatusPolicy.messageResource(
                appLockEnabled = getSharedPreferences("security", MODE_PRIVATE).getBoolean("app_lock_enabled", false),
                connected = Connection.connected,
                recentHandshake = Connection.recentHandshake,
                busy = Connection.busy,
                termsAccepted = TermsAcceptanceStore.from(applicationContext).hasAcceptedCurrentVersion(),
                appInventoryConsentAccepted = AppInventoryConsentStore.from(applicationContext).hasAcceptedCurrentVersion(),
                state = Connection.state
            )
            val tileText = TilePresentationPolicy.textResources(Build.VERSION.SDK_INT, status)
            tile.label = getString(tileText.label)
            if (Build.VERSION.SDK_INT >= 29) {
                tileText.subtitle?.let { tile.subtitle = getString(it) }
            }
            tile.state = if (Connection.connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    private fun connectFromTile() {
        if (getSharedPreferences("security", MODE_PRIVATE).getBoolean("app_lock_enabled", false)) {
            openDashboard()
            return
        }
        when (
            ConnectionConsentPolicy.requirement(
                termsAccepted = TermsAcceptanceStore.from(applicationContext).hasAcceptedCurrentVersion(),
                appInventoryConsentAccepted = AppInventoryConsentStore.from(applicationContext).hasAcceptedCurrentVersion()
            )
        ) {
            ConnectionConsentRequirement.TERMS -> {
                Connection.enforceTermsAcceptance(applicationContext)
                openDashboard()
                return
            }
            ConnectionConsentRequirement.APP_INVENTORY -> {
                Connection.message = getString(R.string.app_inventory_consent_required)
                openDashboard()
                return
            }
            ConnectionConsentRequirement.NONE -> Unit
        }
        val profile = runCatching { ProfileStore(ProfileVault(applicationContext)).read().active }.getOrNull()
        val packages = getSharedPreferences("selection", MODE_PRIVATE).getStringSet("packages", emptySet())?.toSet().orEmpty()
        val mode = ApplicationRoutingMode.fromStored(getSharedPreferences("selection", MODE_PRIVATE).getString("routing_mode", null))
        if (profile == null || (packages.isEmpty() && mode == ApplicationRoutingMode.INCLUDE_SELECTED)) {
            openDashboard()
            return
        }
        if (mode != ApplicationRoutingMode.INCLUDE_SELECTED) {
            // The dashboard presents the explicit all-traffic warning before broad routing.
            openDashboard()
            return
        }
        val permission = VpnService.prepare(this)
        if (permission != null) {
            openDashboard()
            return
        }

        Connection.appContext = applicationContext
        Connection.activeProfileId = profile.id
        Connection.wasInterruptedUnexpectedly = false
        Connection.resetMissingHandshakeRecovery()
        if (Connection.backend == null) Connection.backend = GoBackend(applicationContext)
        Connection.busy = true
        Connection.message = null
        Connection.state = Connection.State.CONNECTING
        Connection.activeConfig = null
        Connection.recentHandshake = false
        Connection.latestHandshakeAtMs = 0L
        Connection.firstHandshakeResponseMs = null
        Connection.handshakeStartedAtMs = System.currentTimeMillis()
        Connection.tunnelStartedAtMs = 0L
        Connection.downloadBytesPerSecond = 0L
        Connection.uploadBytesPerSecond = 0L
        Connection.launchAfterHandshake = null
        Connection.showOpenAppsAfterHandshake = false
        updateTileState()
        Connection.scope.launch {
            try {
                check(Connection.persistDesiredConnectionIntent(applicationContext, desired = true)) {
                    "Could not persist VPN connection intent"
                }
                val config = withContext(Dispatchers.IO) { TunnelConfig.forRoutingMode(profile.config, packages, mode) }
                Connection.activeConfig = config
                startForegroundService(Intent(this@OurRouteTileService, ConnectionService::class.java))
                val result = withContext(Dispatchers.IO) { Connection.backend!!.setState(Connection.tunnel, Tunnel.State.UP, config) }
                check(result == Tunnel.State.UP)
                Connection.state = Connection.State.AWAITING_HANDSHAKE
            } catch (_: Exception) {
                Connection.activeConfig = null
                Connection.state = Connection.State.CONNECTION_FAILED
                Connection.message = getString(R.string.tile_connect_failed_message)
                Connection.persistDesiredConnectionIntent(applicationContext, desired = false)
                stopService(Intent(this@OurRouteTileService, ConnectionService::class.java))
            } finally {
                Connection.busy = false
                updateTileState()
            }
        }
    }

    private fun disconnectFromTile() {
        val backend = Connection.backend ?: run { openDashboard(); return }
        Connection.busy = true
        Connection.disconnectRequested = true
        Connection.state = Connection.State.DISCONNECTED
        Connection.showOpenApps = false
        updateTileState()
        Connection.scope.launch {
            try {
                check(Connection.persistDesiredConnectionIntent(applicationContext, desired = false)) {
                    "Could not persist VPN disconnect intent"
                }
                withContext(Dispatchers.IO) { backend.setState(Connection.tunnel, Tunnel.State.DOWN, null) }
                stopService(Intent(this@OurRouteTileService, ConnectionService::class.java))
                Connection.message = null
            } catch (_: Exception) {
                Connection.disconnectRequested = false
                Connection.state = if (Connection.connected) Connection.State.CONNECTED else Connection.State.INTERRUPTED
                Connection.message = getString(R.string.tile_disconnect_failed_message)
                Connection.restoreDesiredIntentAfterDisconnectFailure(
                    getSharedPreferences("connection", MODE_PRIVATE), Connection.connected
                )
            } finally {
                Connection.busy = false
                updateTileState()
            }
        }
    }

    private fun openDashboard() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            startActivityAndCollapse(pending)
        } else {
            startActivity(intent)
        }
    }
}
