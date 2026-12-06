package my.ourtech.route

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalContext

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Gaming-focused view; live network values come from WireGuard statistics sampled by the service. */
@Composable
fun GamingDashboard(
    landscape: Boolean,
    profileName: String,
    launchableApps: List<Pair<String, String>>,
    launchPackage: String,
    onLaunchPackageChange: (String) -> Unit,
    onManageApps: () -> Unit,
    onManageProfiles: () -> Unit
) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val connected = Connection.connected
    val verified = connected && Connection.recentHandshake
    val launchName = launchableApps.firstOrNull { it.first == launchPackage }?.second
    val handshake = when {
        !connected -> stringResource(R.string.dashboard_connection_not_connected)
        Connection.latestHandshakeAtMs <= 0L -> stringResource(R.string.dashboard_waiting_for_server)
        else -> pluralStringResource(R.plurals.dashboard_seconds_ago, ((now - Connection.latestHandshakeAtMs).coerceAtLeast(0L) / 1000L).toInt(), ((now - Connection.latestHandshakeAtMs).coerceAtLeast(0L) / 1000L))
    }
    val duration = if (Connection.tunnelStartedAtMs <= 0L) stringResource(R.string.common_not_measured) else formatDuration(now - Connection.tunnelStartedAtMs)
    val status = when {
        !connected -> stringResource(R.string.dashboard_ready)
        verified -> stringResource(R.string.dashboard_tunnel_verified)
        Connection.state == Connection.State.DEGRADED -> stringResource(R.string.dashboard_no_recent_handshake)
        else -> stringResource(R.string.dashboard_checking_handshake)
    }
    val statusColor = if (verified) Color(0xFF72E0B2) else Color(0xFFFFC276)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(26.dp), color = Color(0xFF151F35), modifier = Modifier.fillMaxWidth()) {
            if (landscape) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.ui_play_on_your_route_792199c1), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(status, color = statusColor, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    Text("🎮", style = MaterialTheme.typography.headlineMedium)
                }
            } else {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ui_play_on_your_route_792199c1), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(status, color = statusColor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (verified) stringResource(R.string.ui_the_selected_apps_are_routed_t_e5fdf826)
                        else stringResource(R.string.ui_ourroute_waits_for_a_recent_wi_7acc608c),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (landscape) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LaunchCard(launchName, launchPackage, launchableApps, onLaunchPackageChange, onManageApps)
                    ProfileCard(profileName, onManageProfiles)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stats(context, landscape = true, handshake, duration)
                    LimitationNote()
                }
            }
        } else {
            LaunchCard(launchName, launchPackage, launchableApps, onLaunchPackageChange, onManageApps)
            ProfileCard(profileName, onManageProfiles)
            Stats(context, landscape = false, handshake, duration)
            LimitationNote()
        }
    }
}

@Composable
private fun LaunchCard(
    launchName: String?,
    launchPackage: String,
    launchableApps: List<Pair<String, String>>,
    onLaunchPackageChange: (String) -> Unit,
    onManageApps: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.ui_launch_target_bef079e4), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
            TextButton(onClick = { expanded = true }, enabled = launchableApps.isNotEmpty(), modifier = Modifier.ourRouteDpadFocusRing()) {
                Text(launchName ?: stringResource(R.string.ui_select_a_routed_app_2e5ab7fa), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                launchableApps.forEach { (packageName, name) ->
                DropdownMenuItem(text = { Text(name) }, modifier = Modifier.ourRouteDpadFocusRing(), onClick = { onLaunchPackageChange(packageName); expanded = false })
                }
            }
            Text(stringResource(R.string.ui_only_apps_selected_for_vpn_rou_7027c5d6), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onManageApps, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_manage_routed_apps_8ac5a145)) }
        }
    }
}

@Composable
private fun ProfileCard(profileName: String, onManageProfiles: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.ui_wireguard_profile_faf8286b), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
            Text(profileName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = onManageProfiles, modifier = Modifier.ourRouteDpadFocusRing()) { Text(stringResource(R.string.ui_choose_profile_98e5c453)) }
        }
    }
}

@Composable
private fun Stats(context: android.content.Context, landscape: Boolean, handshake: String, duration: String) {
    val first = listOf(context.getString(R.string.dashboard_handshake_age) to handshake, context.getString(R.string.dashboard_session) to duration)
    val second = listOf(context.getString(R.string.dashboard_download) to formatRate(context, Connection.downloadBytesPerSecond), context.getString(R.string.dashboard_upload) to formatRate(context, Connection.uploadBytesPerSecond))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ui_live_tunnel_393ba0a0), style = MaterialTheme.typography.labelMedium, color = Color(0xFF9DB4FF), fontWeight = FontWeight.Bold)
        listOf(first, second).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { (label, value) ->
                    Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = Color(0xFF141B28)), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.size(3.dp))
                            Text(
                                value,
                                style = if (landscape) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF141B28)), shape = RoundedCornerShape(16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.ui_connect_to_first_handshake_3c49550a), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.ui_setup_response_not_game_rtt_3b0ed8ac), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    HandshakeResponseTiming.format(context, Connection.firstHandshakeResponseMs),
                    style = if (landscape) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        if (!landscape) Spacer(Modifier.height(1.dp))
    }
}

@Composable
private fun LimitationNote() {
    Text(
        stringResource(R.string.ui_the_setup_response_measures_co_96b8b3d7),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

private fun formatDuration(milliseconds: Long): String {
    val seconds = (milliseconds.coerceAtLeast(0L) / 1000L)
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainder = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, remainder) else "%02d:%02d".format(minutes, remainder)
}

internal fun formatRate(context: android.content.Context, bytesPerSecond: Long): String {
    val value = bytesPerSecond.coerceAtLeast(0L)
    return if (value >= 1_000_000) context.getString(R.string.dashboard_rate_megabytes, value / 1_000_000.0)
    else if (value >= 1_000) context.getString(R.string.dashboard_rate_kilobytes, value / 1_000.0)
    else context.getString(R.string.dashboard_rate_bytes, value)
}
