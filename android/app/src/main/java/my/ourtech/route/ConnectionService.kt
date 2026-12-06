package my.ourtech.route

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import com.wireguard.android.backend.GoBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps the VPN process visible while a connection is active. */
class ConnectionService : Service() {
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastReceivedBytes = 0L
    private var lastSentBytes = 0L
    private var lastSampleAtMs = 0L
    private var lastBenchmarkedAttemptAtMs = 0L
    private val networkObservationLock = Any()
    private var networkObservationState = DefaultNetworkObservationState()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    companion object {
        private const val CONNECTION_NOTIFICATION_ID = 1
        private const val CONNECTION_CHANNEL_ID = "connection"
        private const val ALERT_ID = 2

        internal fun updateStatusNotification(context: Context, state: Connection.State) {
            try {
                context.getSystemService(NotificationManager::class.java)
                    .notify(CONNECTION_NOTIFICATION_ID, statusNotification(context, state))
            } catch (_: SecurityException) {
                // Notification permission can change while the foreground service is active.
            }
        }

        private fun statusNotification(context: Context, state: Connection.State): android.app.Notification =
            android.app.Notification.Builder(context, CONNECTION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(context.getString(ConnectionNotificationPolicy.messageResource(state)))
                .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true)
                .build()

        fun showUnexpectedDisconnect(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            manager.createNotificationChannel(NotificationChannel("connection_alerts", context.getString(R.string.notification_channel_alerts), NotificationManager.IMPORTANCE_HIGH))
            val openApp = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = android.app.Notification.Builder(context, "connection_alerts")
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(context.getString(R.string.notification_vpn_stopped))
                .setContentText(context.getString(R.string.notification_selected_apps_may_use_normal_network))
                .setStyle(android.app.Notification.BigTextStyle().bigText(context.getString(R.string.notification_unexpected_stop_long)))
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .build()
            try { manager.notify(ALERT_ID, notification) } catch (_: SecurityException) { /* Permission can change at any time. */ }
        }

        fun clearDisconnectAlert(context: Context) {
            context.getSystemService(NotificationManager::class.java).cancel(ALERT_ID)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.i("OurRouteRecovery", "ConnectionService created")
        Connection.appContext = applicationContext
        if (Connection.backend == null) Connection.backend = GoBackend(applicationContext)
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val update = synchronized(networkObservationLock) {
                    DefaultNetworkObservationPolicy.onAvailable(networkObservationState, network.networkHandle)
                        .also { networkObservationState = it.state }
                }
                if (update.shouldRebindTunnel) Connection.onNetworkAvailable(applicationContext)
            }

            override fun onLost(network: Network) {
                val update = synchronized(networkObservationLock) {
                    DefaultNetworkObservationPolicy.onLost(networkObservationState, network.networkHandle)
                        .also { networkObservationState = it.state }
                }
                if (update.currentDefaultWasLost) Connection.onNetworkLost(applicationContext)
            }
        }
        networkCallback = callback
        Connection.networkMonitoringAvailable = runCatching {
            connectivity.registerDefaultNetworkCallback(callback)
            true
        }.getOrElse { error ->
            Log.w("OurRouteRecovery", "Default-network monitoring unavailable: ${error.javaClass.simpleName}")
            false
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CONNECTION_CHANNEL_ID, getString(R.string.notification_channel_connection), NotificationManager.IMPORTANCE_LOW))
        val notification = statusNotification(this, Connection.state)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, notification)
        monitorScope.launch(Dispatchers.Main.immediate) {
            snapshotFlow { Connection.state }
                .distinctUntilChanged()
                .collect { state -> updateStatusNotification(applicationContext, state) }
        }
        monitorScope.launch {
            while (isActive) {
                if (Connection.connected) {
                    val stats = try { Connection.backend?.getStatistics(Connection.tunnel) } catch (_: Exception) { null }
                    val now = System.currentTimeMillis()
                    val observedLatest = stats?.peers()?.mapNotNull { peer ->
                        stats.peer(peer)?.latestHandshakeEpochMillis()?.takeIf { it > 0 && it <= now }
                    }?.maxOrNull() ?: 0L
                    val latest = HandshakeObservationPolicy.latestHandshake(
                        previousMs = Connection.latestHandshakeAtMs,
                        statsAvailable = stats != null,
                        observedMs = observedLatest
                    )
                    val attemptStartedAtMs = Connection.handshakeStartedAtMs
                    val responseMs = HandshakeResponseTiming.elapsedMs(attemptStartedAtMs, latest)
                    val profileId = Connection.activeProfileId
                    val updatedBenchmarks = if (
                        responseMs != null && responseMs <= HandshakeResponseSeries.MAX_SAMPLE_MS &&
                        attemptStartedAtMs != lastBenchmarkedAttemptAtMs && profileId != null
                    ) {
                        lastBenchmarkedAttemptAtMs = attemptStartedAtMs
                        runCatching {
                            HandshakeResponseBenchmarkStore(
                                ProfileVault(applicationContext, "handshake-benchmarks.enc", "ourroute-handshake-benchmarks-v1")
                            ).record(profileId, responseMs)
                        }.onFailure { error -> Log.e("OurRouteBenchmark", "Could not save handshake sample: ${error.javaClass.simpleName}") }.getOrNull()
                    } else null
                    val fresh = HandshakeFreshnessPolicy.isRecent(latest, now)
                    val received = stats?.totalRx() ?: Connection.receivedBytes
                    val sent = stats?.totalTx() ?: Connection.sentBytes
                    val elapsed = if (lastSampleAtMs == 0L) 0L else now - lastSampleAtMs
                    val downloadRate = TrafficRate.bytesPerSecond(received, lastReceivedBytes, elapsed)
                    val uploadRate = TrafficRate.bytesPerSecond(sent, lastSentBytes, elapsed)
                    lastReceivedBytes = received
                    lastSentBytes = sent
                    lastSampleAtMs = now
                    withContext(Dispatchers.Main.immediate) {
                        if (updatedBenchmarks != null) Connection.responseBenchmarks = updatedBenchmarks
                        Connection.latestHandshakeAtMs = latest
                        Connection.recentHandshake = fresh
                        if (Connection.firstHandshakeResponseMs == null) {
                            Connection.firstHandshakeResponseMs = HandshakeResponseTiming.elapsedMs(Connection.handshakeStartedAtMs, latest)
                        }
                        Connection.receivedBytes = received
                        Connection.sentBytes = sent
                        Connection.downloadBytesPerSecond = downloadRate
                        Connection.uploadBytesPerSecond = uploadRate
                        Connection.state = ConnectionHandshakeStatePolicy.state(
                            interfaceUp = Connection.connected,
                            recentHandshake = fresh,
                            handshakeStartedAtMs = Connection.handshakeStartedAtMs,
                            nowMs = now,
                            timeoutMs = applicationContext.getSharedPreferences("connection", MODE_PRIVATE)
                                .getInt("connect_timeout_seconds", 30).coerceIn(15, 60) * 1_000L
                        )
                        when (Connection.state) {
                            Connection.State.CONNECTED -> {
                                Connection.resetMissingHandshakeRecovery()
                                ConnectionMessages.afterVerifiedRecovery(Connection.wasInterruptedUnexpectedly)?.let { recoveredMessage ->
                                    Connection.message = getString(recoveredMessage)
                                    Connection.wasInterruptedUnexpectedly = false
                                    clearDisconnectAlert(applicationContext)
                                }
                                if (Connection.message == getString(R.string.connection_rechecking_network)) {
                                    Connection.message = getString(R.string.connection_recovered)
                                }
                                if (Connection.message == getString(R.string.connection_handshake_recovering)) {
                                    Connection.message = getString(R.string.connection_recovered)
                                }
                                if (Connection.message == getString(R.string.notification_handshake_missing)) Connection.message = null
                            }
                            Connection.State.DEGRADED -> {
                                if (Connection.message == null) Connection.message = getString(R.string.notification_handshake_missing)
                                Connection.recoverMissingHandshake(applicationContext)
                            }
                            else -> Unit
                        }
                        OurRouteTileService.refresh(applicationContext)
                    }
                }
                val ageOfAttempt = System.currentTimeMillis() - Connection.handshakeStartedAtMs
                val responsePending = Connection.connected && Connection.firstHandshakeResponseMs == null
                delay(
                    when {
                        responsePending && ageOfAttempt < 30_000L -> 250L
                        responsePending -> 1_000L
                        else -> 3_000L
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        Log.i("OurRouteRecovery", "ConnectionService destroyed")
        networkCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        Connection.networkMonitoringAvailable = null
        monitorScope.cancel()
        super.onDestroy()
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android may restart a sticky service with either its prior start intent
        // or a null intent. The desired-connection guard makes this safe for
        // normal starts and lets either restart form recover the tunnel.
        Log.i("OurRouteRecovery", "ConnectionService started: nullIntent=${intent == null}")
        if (!TermsAcceptanceStore.from(this).hasAcceptedCurrentVersion()) {
            Connection.enforceTermsAcceptance(applicationContext)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        Connection.restoreDesiredConnection(this, this)
        return START_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
