package my.ourtech.route

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.annotation.SuppressLint
import androidx.core.content.edit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object Connection {
    enum class State { DISCONNECTED, CONNECTING, AWAITING_HANDSHAKE, CONNECTED, DEGRADED, RECONNECTING, INTERRUPTED, CONNECTION_FAILED }
    private const val PREFERENCES = "connection"
    private const val DESIRED = "desired_connected"
    // All construction sites normalize to applicationContext before storing.
    @SuppressLint("StaticFieldLeak")
    var backend: GoBackend? = null
    var appContext: Context? = null
    fun text(resourceId: Int): String = appContext?.getString(resourceId).orEmpty()

    /** Persist the observed tunnel state if a requested disconnect did not complete. */
    @SuppressLint("ApplySharedPref")
    fun restoreDesiredIntentAfterDisconnectFailure(preferences: SharedPreferences, stillConnected: Boolean) {
        persistDesiredConnectionIntent(preferences, stillConnected)
    }

    /** Durably save connection intent before a VPN backend transition. */
    @SuppressLint("ApplySharedPref", "UseKtx")
    fun persistDesiredConnectionIntent(preferences: SharedPreferences, desired: Boolean): Boolean =
        preferences.edit().putBoolean(DESIRED, desired).commit()

    suspend fun persistDesiredConnectionIntent(context: Context, desired: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            persistDesiredConnectionIntent(
                context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE),
                desired
            )
        }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var pendingProfile: String? = null
    var pendingApps: Set<String> = emptySet()
    var pendingLaunchPackage: String? = null
    var pendingRoutingMode: ApplicationRoutingMode = ApplicationRoutingMode.INCLUDE_SELECTED
    var connected by mutableStateOf(false)
    var state by mutableStateOf(State.DISCONNECTED)
    var networkMonitoringAvailable by mutableStateOf<Boolean?>(null)
    var activeConfig: com.wireguard.config.Config? = null
    @Volatile var activeProfileId: String? = null
    @Volatile var wasInterruptedUnexpectedly = false
    @Volatile var localDataResetInProgress = false
    var responseBenchmarks by mutableStateOf<Map<String, HandshakeResponseSeries>>(emptyMap())
    private var recoveryGeneration = 0
    private var missingHandshakeRecoveryAttempts = 0
    @Volatile private var consentShutdownInProgress = false
    var recentHandshake by mutableStateOf(false)
    @Volatile var handshakeStartedAtMs = 0L
    @Volatile private var networkRebindInProgress = false
    var latestHandshakeAtMs by mutableLongStateOf(0L)
    var firstHandshakeResponseMs by mutableStateOf<Long?>(null)
    var receivedBytes by mutableLongStateOf(0L)
    var sentBytes by mutableLongStateOf(0L)
    var downloadBytesPerSecond by mutableLongStateOf(0L)
    var uploadBytesPerSecond by mutableLongStateOf(0L)
    var tunnelStartedAtMs by mutableLongStateOf(0L)
    var launchAfterHandshake: String? = null
    var showOpenAppsAfterHandshake = false
    var disconnectRequested = false
    var showOpenApps by mutableStateOf(false)

    /** Drop process-wide tunnel/session data after a confirmed local-data reset. */
    fun clearMemoryAfterLocalDataReset() {
        recoveryGeneration++
        missingHandshakeRecoveryAttempts = 0
        connected = false
        busy = false
        message = null
        backend = null
        activeConfig = null
        activeProfileId = null
        pendingProfile = null
        pendingApps = emptySet()
        pendingLaunchPackage = null
        pendingRoutingMode = ApplicationRoutingMode.INCLUDE_SELECTED
        wasInterruptedUnexpectedly = false
        responseBenchmarks = emptyMap()
        recentHandshake = false
        handshakeStartedAtMs = 0L
        latestHandshakeAtMs = 0L
        firstHandshakeResponseMs = null
        receivedBytes = 0L
        sentBytes = 0L
        downloadBytesPerSecond = 0L
        uploadBytesPerSecond = 0L
        tunnelStartedAtMs = 0L
        launchAfterHandshake = null
        showOpenAppsAfterHandshake = false
        showOpenApps = false
        disconnectRequested = false
        networkRebindInProgress = false
        networkMonitoringAvailable = null
        consentShutdownInProgress = false
        state = State.DISCONNECTED
        localDataResetInProgress = false
    }

    /** Best-effort recovery when Android starts the service while a connection is still desired. */
    fun restoreDesiredConnection(context: Context, service: ConnectionService? = null) {
        val safeContext = context.applicationContext
        appContext = safeContext
        val preferences = safeContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val decision = ConnectionRestorePolicy.decide(
            termsAccepted = TermsAcceptanceStore.from(safeContext).hasAcceptedCurrentVersion(),
            appInventoryConsentAccepted = AppInventoryConsentStore.from(safeContext).hasAcceptedCurrentVersion(),
            desired = preferences.getBoolean(DESIRED, false),
            automaticReconnect = preferences.getBoolean("auto_reconnect", true),
            busy = busy,
            connected = connected
        )
        if (decision == ConnectionRestoreDecision.TERMS_REQUIRED) {
            enforceTermsAcceptance(safeContext)
            service?.stopSelf()
            return
        }
        if (decision == ConnectionRestoreDecision.APP_INVENTORY_CONSENT_REQUIRED) {
            message = text(R.string.app_inventory_consent_required)
            enforceAppInventoryConsent(safeContext)
            service?.stopSelf()
            return
        }
        if (decision == ConnectionRestoreDecision.ALREADY_ACTIVE) {
            android.util.Log.i("OurRouteRecovery", "Restore skipped: busy=$busy connected=$connected")
            return
        }
        if (backend == null) backend = GoBackend(safeContext)
        when (decision) {
            ConnectionRestoreDecision.AUTOMATIC_RECONNECT_DISABLED -> {
                state = State.INTERRUPTED
                message = text(R.string.connection_auto_reconnect_off)
                scope.launch {
                    val saved = runCatching {
                        persistDesiredConnectionIntent(safeContext, desired = false)
                    }.getOrDefault(false)
                    if (!saved) {
                        android.util.Log.e("OurRouteRecovery", "Could not persist disabled automatic-reconnect intent")
                        message = text(R.string.connection_reconnect_preference_save_failed)
                        return@launch
                    }
                    service?.stopSelf()
                        ?: safeContext.stopService(Intent(safeContext, ConnectionService::class.java))
                    OurRouteTileService.refresh(safeContext)
                }
                return
            }
            ConnectionRestoreDecision.ALREADY_ACTIVE -> {
                android.util.Log.i("OurRouteRecovery", "Restore skipped: busy=$busy connected=$connected")
                return
            }
            ConnectionRestoreDecision.APP_INVENTORY_CONSENT_REQUIRED -> error("App inventory gate handled above")
            ConnectionRestoreDecision.NO_SAVED_CONNECTION -> {
                android.util.Log.i("OurRouteRecovery", "Restore skipped: connection is not desired")
                service?.stopSelf() ?: safeContext.stopService(Intent(safeContext, ConnectionService::class.java))
                return
            }
            ConnectionRestoreDecision.TERMS_REQUIRED -> error("Terms gate handled above")
            ConnectionRestoreDecision.RESTORE -> Unit
        }
        android.util.Log.i("OurRouteRecovery", "Restoring saved connection")
        busy = true
        state = State.RECONNECTING
        message = text(R.string.connection_restoring)
        handshakeStartedAtMs = System.currentTimeMillis()
        latestHandshakeAtMs = 0L
        recentHandshake = false
        firstHandshakeResponseMs = null
        if (service == null) {
            try {
                safeContext.startForegroundService(Intent(safeContext, ConnectionService::class.java))
            } catch (error: Exception) {
                android.util.Log.e("OurRouteRecovery", "Could not restart foreground service: ${error.javaClass.simpleName}")
                busy = false
                state = State.INTERRUPTED
                message = text(R.string.connection_restart_failed)
                safeContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit { putBoolean(DESIRED, false) }
                return
            }
        }
        scope.launch {
            try {
                val (config, restoredProfileId) = withContext(Dispatchers.IO) {
                    val profile = ProfileStore(ProfileVault(safeContext)).read().active
                        ?: error("No saved profile")
                    val selected = safeContext.getSharedPreferences("selection", Context.MODE_PRIVATE)
                        .getStringSet("packages", emptySet())?.toSet() ?: emptySet()
                    val routingMode = ApplicationRoutingMode.fromStored(safeContext.getSharedPreferences("selection", Context.MODE_PRIVATE).getString("routing_mode", null))
                    check(selected.isNotEmpty() || routingMode != ApplicationRoutingMode.INCLUDE_SELECTED)
                    if (routingMode != ApplicationRoutingMode.ALL_APPS && selected.isNotEmpty()) {
                        check(AppInventoryConsentStore.from(safeContext).hasAcceptedCurrentVersion())
                        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        val available = safeContext.packageManager.queryIntentActivities(launcher, 0)
                            .map { it.activityInfo.packageName }.toSet()
                        check(available.containsAll(selected))
                    }
                    TunnelConfig.forRoutingMode(profile.config, selected, routingMode) to profile.id
                }
                // Keep the active config available for network-change and
                // unexpected-drop recovery after an Android process restart.
                activeConfig = config
                activeProfileId = restoredProfileId
                check(VpnService.prepare(safeContext) == null)
                val state = withContext(Dispatchers.IO) { backend!!.setState(tunnel, Tunnel.State.UP, config) }
                check(state == Tunnel.State.UP)
                this@Connection.state = State.AWAITING_HANDSHAKE
                message = null
                android.util.Log.i("OurRouteRecovery", "Backend restored the tunnel")
            } catch (error: Exception) {
                android.util.Log.e("OurRouteRecovery", "Restore failed: ${error.javaClass.simpleName}")
                persistDesiredConnectionIntent(safeContext, desired = false)
                this@Connection.state = State.INTERRUPTED
                message = text(R.string.connection_restore_failed)
                ConnectionService.showUnexpectedDisconnect(safeContext)
                if (service != null) service.stopSelf()
                else safeContext.stopService(Intent(safeContext, ConnectionService::class.java))
            } finally { busy = false }
        }
    }
    val tunnel = object : Tunnel {
        override fun getName() = "OurRoute"
        override fun onStateChange(newState: Tunnel.State) {
            Handler(Looper.getMainLooper()).post {
                val context = appContext
                if (newState == Tunnel.State.UP && context != null) {
                    if (!TermsAcceptanceStore.from(context).hasAcceptedCurrentVersion()) {
                        enforceTermsAcceptance(context)
                        return@post
                    }
                    if (!AppInventoryConsentStore.from(context).hasAcceptedCurrentVersion()) {
                        message = text(R.string.app_inventory_consent_required)
                        enforceAppInventoryConsent(context)
                        return@post
                    }
                }
                val wasConnected = connected
                val userDisconnected = disconnectRequested || localDataResetInProgress
                val connectionWasDesired = appContext?.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                    ?.getBoolean(DESIRED, false) == true
                val networkRebind = newState == Tunnel.State.DOWN && networkRebindInProgress && connectionWasDesired && !disconnectRequested
                android.util.Log.i("OurRouteRecovery", "Tunnel callback: state=$newState wasConnected=$wasConnected userDisconnect=$userDisconnected desired=$connectionWasDesired")
                connected = newState == Tunnel.State.UP
                if (newState == Tunnel.State.UP && networkRebindInProgress) networkRebindInProgress = false
                if (connected) state = State.AWAITING_HANDSHAKE else if (wasConnected && !disconnectRequested) state = State.INTERRUPTED
                if (connected) {
                    if (handshakeStartedAtMs == 0L) handshakeStartedAtMs = System.currentTimeMillis()
                    if (tunnelStartedAtMs == 0L) tunnelStartedAtMs = System.currentTimeMillis()
                }
                if (connected) {
                    appContext?.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)?.edit {
                        putBoolean(DESIRED, true)
                    }
                }
                appContext?.let(OurRouteTileService::refresh)
                if (!connected) {
                    recentHandshake = false
                    handshakeStartedAtMs = 0L
                    tunnelStartedAtMs = NetworkChangeRecoveryPolicy.sessionStartedAtAfterDown(tunnelStartedAtMs, networkRebind)
                    downloadBytesPerSecond = 0L
                    uploadBytesPerSecond = 0L
                    if (wasConnected && !userDisconnected && !networkRebind) {
                        wasInterruptedUnexpectedly = true
                        message = text(R.string.connection_unexpected_disconnect)
                        appContext?.let(ConnectionService::showUnexpectedDisconnect)
                    }
                    val config = activeConfig
                    val connectionStillDesired = appContext?.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                        ?.getBoolean(DESIRED, false) == true
                    if (networkRebind && connectionStillDesired) {
                        state = State.RECONNECTING
                        message = text(R.string.connection_rechecking_network)
                    } else if (wasConnected && !userDisconnected && config != null && appContext != null) {
                        scheduleRecovery(appContext!!, config)
                    } else if (connectionStillDesired && !userDisconnected) {
                        // A new process starts with empty in-memory tunnel state. Keep
                        // the sticky service alive while it restores the saved profile.
                        state = State.RECONNECTING
                        message = text(R.string.connection_restoring)
                        disconnectRequested = false
                    } else {
                        if (userDisconnected) { wasInterruptedUnexpectedly = false; networkRebindInProgress = false; state = State.DISCONNECTED; activeConfig = null; activeProfileId = null; launchAfterHandshake = null; showOpenAppsAfterHandshake = false }
                        disconnectRequested = false
                        android.util.Log.i("OurRouteRecovery", "Stopping connection service after down callback")
                        appContext?.stopService(Intent(appContext, ConnectionService::class.java))
                    }
                }
            }
        }
    }

    private fun scheduleRecovery(context: Context, config: com.wireguard.config.Config, rebindActiveTunnel: Boolean = false) {
        if (busy) return
        if (!TermsAcceptanceStore.from(context).hasAcceptedCurrentVersion()) {
            enforceTermsAcceptance(context)
            return
        }
        if (!AppInventoryConsentStore.from(context).hasAcceptedCurrentVersion()) {
            message = text(R.string.app_inventory_consent_required)
            enforceAppInventoryConsent(context)
            return
        }
        if (!context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean("auto_reconnect", true)) {
            state = State.INTERRUPTED
            busy = false
            message = text(R.string.connection_interrupted_auto_off)
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit { putBoolean(DESIRED, false) }
            showUnexpectedDisconnect(context)
            context.stopService(Intent(context, ConnectionService::class.java))
            return
        }
        val attemptGeneration = ++recoveryGeneration
        state = State.RECONNECTING
        networkRebindInProgress = rebindActiveTunnel
        recentHandshake = false
        handshakeStartedAtMs = System.currentTimeMillis()
        latestHandshakeAtMs = 0L
        firstHandshakeResponseMs = null
        busy = true
        scope.launch {
            try {
                for (attempt in 0 until RecoveryRetryPolicy.MAX_ATTEMPTS) {
                    val backoffMs = RecoveryRetryPolicy.delayBeforeAttempt(attempt)
                    if (backoffMs > 0L) delay(backoffMs)
                    if (!RecoveryRetryPolicy.isCurrent(attemptGeneration, recoveryGeneration, disconnectRequested)) return@launch
                    if (!TermsAcceptanceStore.from(context).hasAcceptedCurrentVersion()) {
                        enforceTermsAcceptance(context)
                        return@launch
                    }
                    if (!AppInventoryConsentStore.from(context).hasAcceptedCurrentVersion()) {
                        message = text(R.string.app_inventory_consent_required)
                        enforceAppInventoryConsent(context)
                        return@launch
                    }
                    try {
                        if (!rebindActiveTunnel) context.startForegroundService(Intent(context, ConnectionService::class.java))
                        val result = withContext(Dispatchers.IO) {
                            val activeBackend = backend ?: error("VPN backend is unavailable")
                            if (rebindActiveTunnel) {
                                // GoBackend treats UP for its current tunnel/config as a no-op.
                                // Cycle it so newly selected underlay sockets bind on the new network.
                                check(activeBackend.setState(tunnel, Tunnel.State.DOWN, null) == Tunnel.State.DOWN)
                            }
                            activeBackend.setState(tunnel, Tunnel.State.UP, config)
                        }
                        if (!RecoveryRetryPolicy.isCurrent(attemptGeneration, recoveryGeneration, disconnectRequested)) return@launch
                        if (result == Tunnel.State.UP) {
                            activeConfig = config
                            state = State.AWAITING_HANDSHAKE
                            return@launch
                        }
                    } catch (_: Exception) { /* Retry with bounded exponential backoff. */ }
                }
                state = State.CONNECTION_FAILED
                message = text(R.string.connection_recovery_failed)
                showUnexpectedDisconnect(context)
                persistDesiredConnectionIntent(context, desired = false)
                context.stopService(Intent(context, ConnectionService::class.java))
            } finally {
                // An older, invalidated recovery job must not make the newer
                // operation appear idle while it is still using the backend.
                if (attemptGeneration == recoveryGeneration) busy = false
                if (attemptGeneration == recoveryGeneration && state == State.CONNECTION_FAILED) networkRebindInProgress = false
            }
        }
    }

    /** Re-establish an active tunnel after it becomes degraded without a recent peer handshake. */
    fun recoverMissingHandshake(context: Context) {
        val safeContext = context.applicationContext
        val preferences = safeContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val shouldRecover = MissingHandshakeRecoveryPolicy.shouldRecover(
            state = state,
            interfaceUp = connected,
            hasConfig = activeConfig != null,
            connectionDesired = preferences.getBoolean(DESIRED, false),
            automaticReconnect = preferences.getBoolean("auto_reconnect", true),
            operationBusy = busy,
            completedRecoveries = missingHandshakeRecoveryAttempts
        )
        if (!shouldRecover) {
            val automaticReconnect = preferences.getBoolean("auto_reconnect", true)
            if (state == State.DEGRADED && connected && activeConfig != null &&
                preferences.getBoolean(DESIRED, false) && automaticReconnect && !busy &&
                missingHandshakeRecoveryAttempts >= MissingHandshakeRecoveryPolicy.MAX_RECOVERIES
            ) {
                message = text(R.string.connection_handshake_recovery_exhausted)
            }
            return
        }
        val config = activeConfig ?: return
        missingHandshakeRecoveryAttempts++
        message = text(R.string.connection_handshake_recovering)
        scheduleRecovery(safeContext, config, rebindActiveTunnel = true)
    }

    fun resetMissingHandshakeRecovery() {
        missingHandshakeRecoveryAttempts = 0
    }

    fun onNetworkLost(context: Context) {
        if (!connected || activeConfig == null || !context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(DESIRED, false)) return
        val automaticReconnect = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean("auto_reconnect", true)
        state = if (automaticReconnect) State.RECONNECTING else State.INTERRUPTED
        message = text(if (automaticReconnect) R.string.connection_waiting_network else R.string.connection_auto_reconnect_off)
    }

    fun onNetworkAvailable(context: Context) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        when (NetworkChangeRecoveryPolicy.action(
            termsAccepted = TermsAcceptanceStore.from(context).hasAcceptedCurrentVersion(),
            tunnelUp = connected,
            hasConfig = activeConfig != null,
            connectionDesired = preferences.getBoolean(DESIRED, false),
            automaticReconnect = preferences.getBoolean("auto_reconnect", true),
            operationBusy = busy
        )) {
            NetworkChangeRecoveryAction.IGNORE -> return
            NetworkChangeRecoveryAction.ENFORCE_TERMS -> {
                enforceTermsAcceptance(context)
                return
            }
            NetworkChangeRecoveryAction.REBIND_TUNNEL -> Unit
        }
        val config = activeConfig ?: return
        message = text(R.string.connection_rechecking_network)
        scheduleRecovery(context.applicationContext, config, rebindActiveTunnel = true)
    }

    /** Clears saved reconnect intent and tears down any tunnel when terms are outdated or declined. */
    fun enforceTermsAcceptance(context: Context) = enforceConsentGate(
        context,
        failureMessageRes = R.string.connection_terms_could_not_stop
    )

    /** Clears saved reconnect intent and tears down any tunnel when app-list consent is missing. */
    fun enforceAppInventoryConsent(context: Context) = enforceConsentGate(
        context,
        failureMessageRes = R.string.app_inventory_consent_disconnect_failed
    )

    private fun enforceConsentGate(context: Context, failureMessageRes: Int) {
        val safeContext = context.applicationContext
        appContext = safeContext
        val preferences = safeContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val desired = preferences.getBoolean(DESIRED, false)
        preferences.edit { putBoolean(DESIRED, false) }
        recoveryGeneration++
        if (consentShutdownInProgress) return
        if (!connected && activeConfig == null && !busy && !desired) {
            safeContext.stopService(Intent(safeContext, ConnectionService::class.java))
            return
        }

        consentShutdownInProgress = true
        disconnectRequested = true
        busy = true
        state = State.DISCONNECTED
        scope.launch {
            var stopped = false
            try {
                val activeBackend = backend ?: GoBackend(safeContext).also { backend = it }
                for (attempt in 0 until 3) {
                    try {
                        val result = withContext(Dispatchers.IO) { activeBackend.setState(tunnel, Tunnel.State.DOWN, null) }
                        if (result == Tunnel.State.DOWN) stopped = true
                    } catch (_: Exception) { /* Retry a shutdown while terms are unaccepted. */ }
                    if (stopped) break
                    if (attempt < 2) delay(300L)
                }
                check(stopped)
            } catch (_: Exception) {
                android.util.Log.e("OurRouteLegal", "Could not stop VPN while required consent is missing")
                message = text(failureMessageRes)
            } finally {
                if (stopped) {
                    connected = false
                    activeConfig = null
                    recentHandshake = false
                    latestHandshakeAtMs = 0L
                    handshakeStartedAtMs = 0L
                    tunnelStartedAtMs = 0L
                    state = State.DISCONNECTED
                } else {
                    state = State.INTERRUPTED
                }
                busy = false
                disconnectRequested = false
                networkRebindInProgress = false
                consentShutdownInProgress = false
                preferences.edit { putBoolean(DESIRED, false) }
                safeContext.stopService(Intent(safeContext, ConnectionService::class.java))
                OurRouteTileService.refresh(safeContext)
            }
        }
    }

    private fun showUnexpectedDisconnect(context: Context) = ConnectionService.showUnexpectedDisconnect(context)
}
