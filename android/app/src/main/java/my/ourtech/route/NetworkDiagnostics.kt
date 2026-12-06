package my.ourtech.route

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wireguard.config.Config
import java.io.ByteArrayInputStream
import java.net.Inet4Address
import java.net.Inet6Address
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Reports configured tunnel facts and WireGuard evidence without claiming app-path verification. */
@Composable
fun NetworkDiagnostics(profile: String?, selectedApps: List<String>) {
    val context = LocalContext.current
    val notConfigured = stringResource(R.string.diagnostic_not_configured)
    val noHandshake = stringResource(R.string.diagnostic_no_handshake)
    val serverResponded = stringResource(R.string.diagnostic_server_responded)
    val notVerified = stringResource(R.string.diagnostic_not_verified)
    val networkMonitorActive = stringResource(R.string.diagnostic_network_monitor_active)
    val networkMonitorUnavailable = stringResource(R.string.diagnostic_network_monitor_unavailable)
    val networkMonitorInactive = stringResource(R.string.diagnostic_network_monitor_inactive)
    val config = remember(profile) {
        profile?.let { runCatching { Config.parse(ByteArrayInputStream(it.toByteArray(Charsets.UTF_8))) }.getOrNull() }
    }
    val peers = config?.peers.orEmpty()
    val endpoints = peers.mapNotNull { it.endpoint?.toString() }.distinct().joinToString(", ").ifBlank { notConfigured }
    val routes = peers.flatMap { it.allowedIps }
    val dns = config?.`interface`?.dnsServers.orEmpty().joinToString(", ") { it.hostAddress ?: it.toString() }.ifBlank { notConfigured }
    val ipv4 = routes.any { it.address is Inet4Address && it.mask == 0 }
    val ipv6 = routes.any { it.address is Inet6Address && it.mask == 0 }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Connection.connected, Connection.latestHandshakeAtMs) {
        if (Connection.connected) {
            while (isActive) {
                now = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }
    val handshakeAge = if (Connection.latestHandshakeAtMs > 0L && Connection.connected) {
        pluralStringResource(R.plurals.diagnostic_seconds_ago, ((now - Connection.latestHandshakeAtMs).coerceAtLeast(0L) / 1000L).toInt(), ((now - Connection.latestHandshakeAtMs).coerceAtLeast(0L) / 1000L))
    } else noHandshake
    val reachability = if (Connection.recentHandshake && Connection.connected) serverResponded else notVerified
    val networkType = NetworkTypeLabel.from(context)
    val connectivity = remember(context) { context.getSystemService(android.net.ConnectivityManager::class.java) }
    var ourRoutePath by remember(connectivity) {
        mutableIntStateOf(DiagnosticAppNetworkPathPolicy.messageResource(DiagnosticAppNetworkPathPolicy.current(context)))
    }
    DisposableEffect(connectivity) {
        fun refreshPath() {
            ourRoutePath = DiagnosticAppNetworkPathPolicy.messageResource(DiagnosticAppNetworkPathPolicy.current(context))
        }
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) = refreshPath()
            override fun onLost(network: android.net.Network) = refreshPath()
            override fun onCapabilitiesChanged(network: android.net.Network, capabilities: android.net.NetworkCapabilities) = refreshPath()
        }
        runCatching { connectivity.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { connectivity.unregisterNetworkCallback(callback) } }
    }
    val networkMonitor = when (Connection.networkMonitoringAvailable) {
        true -> networkMonitorActive
        false -> networkMonitorUnavailable
        null -> networkMonitorInactive
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.ui_network_diagnostics_626fa0a0), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.ui_configuration_and_wireguard_st_dcd6caa6), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ui_server_reachability_fe7f7ace), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                DiagnosticLine(R.string.diagnostic_ourroute_app_path, stringResource(ourRoutePath))
                DiagnosticLine(R.string.diagnostic_handshake, reachability)
                DiagnosticLine(R.string.diagnostic_last_response, handshakeAge)
                DiagnosticLine(R.string.diagnostic_connect_first_handshake, HandshakeResponseTiming.format(context, Connection.firstHandshakeResponseMs))
                DiagnosticLine(R.string.diagnostic_tunnel_interface, if (Connection.connected) stringResource(R.string.diagnostic_active_handshake_separate) else stringResource(R.string.diagnostic_disconnected))
                DiagnosticLine(R.string.diagnostic_wireguard_endpoint, endpoints)
                DiagnosticLine(R.string.diagnostic_underlying_network, networkType)
                DiagnosticLine(R.string.diagnostic_network_change_monitor, networkMonitor)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ui_routing_configuration_25402254), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                DiagnosticLine(R.string.diagnostic_ipv4_default_route, if (ipv4) stringResource(R.string.diagnostic_configured_ipv4) else stringResource(R.string.diagnostic_not_configured))
                DiagnosticLine(R.string.diagnostic_ipv6_default_route, if (ipv6) stringResource(R.string.diagnostic_configured_ipv6) else stringResource(R.string.diagnostic_not_configured))
                DiagnosticLine(R.string.diagnostic_tunnel_dns, dns)
                DiagnosticLine(R.string.diagnostic_selected_apps, selectedApps.size.toString())
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ui_wireguard_counters_22e0a488), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                DiagnosticLine(R.string.diagnostic_received, formatBytes(context, Connection.receivedBytes))
                DiagnosticLine(R.string.diagnostic_sent, formatBytes(context, Connection.sentBytes))
                DiagnosticLine(R.string.diagnostic_current_down_up, "${formatRate(context, Connection.downloadBytesPerSecond)} · ${formatRate(context, Connection.uploadBytesPerSecond)}")
            }
        }
        Text(
            stringResource(R.string.ui_the_setup_response_is_connect__78d42841),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Text(
            stringResource(R.string.diagnostic_ourroute_path_scope),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun DiagnosticLine(label: Int, value: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labelText = stringResource(label)
        if (maxWidth < 380.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(labelText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, fontWeight = FontWeight.Medium, modifier = Modifier.fillMaxWidth())
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    labelText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.9f).widthIn(min = 120.dp)
                )
                Text(
                    value,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1.1f)
                )
            }
        }
    }
}

private fun formatBytes(context: android.content.Context, bytes: Long): String {
    val value = bytes.coerceAtLeast(0L)
    return when {
        value >= 1_000_000_000 -> context.getString(R.string.common_gigabytes, value / 1_000_000_000.0)
        value >= 1_000_000 -> context.getString(R.string.common_megabytes, value / 1_000_000.0)
        value >= 1_000 -> context.getString(R.string.common_kilobytes, value / 1_000.0)
        else -> context.getString(R.string.common_bytes, value)
    }
}
