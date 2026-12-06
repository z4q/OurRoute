package my.ourtech.route

import android.content.Context

data class SanitizedDiagnosticSnapshot(
    val appVersion: String,
    val androidApi: Int,
    val state: String,
    val networkType: String,
    val appNetworkPath: String,
    val routingMode: ApplicationRoutingMode,
    val selectedAppCount: Int,
    val tunnelDurationSeconds: Long,
    val handshakeAgeSeconds: Long?,
    val receivedBytes: Long,
    val sentBytes: Long,
    val receiveRateBytesPerSecond: Long,
    val sendRateBytesPerSecond: Long,
    val ipv4DefaultRouteConfigured: Boolean,
    val ipv6DefaultRouteConfigured: Boolean
)

object DiagnosticReport {
    fun render(context: Context, snapshot: SanitizedDiagnosticSnapshot): String = render(snapshot) { id, args ->
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }

    internal fun render(snapshot: SanitizedDiagnosticSnapshot, resolve: (Int, Array<out Any>) -> String): String = buildString {
        fun line(label: Int, value: Any) { appendLine(resolve(label, arrayOf(value))) }
        appendLine(resolve(R.string.report_title, emptyArray()))
        line(R.string.report_app_version, snapshot.appVersion)
        line(R.string.report_android_api, snapshot.androidApi)
        line(R.string.report_connection_state, snapshot.state)
        line(R.string.report_underlying_network, snapshot.networkType)
        line(R.string.report_ourroute_app_path, snapshot.appNetworkPath)
        line(R.string.report_routing_mode, resolve(snapshot.routingMode.labelRes, emptyArray()))
        line(R.string.report_selected_app_count, snapshot.selectedAppCount.coerceAtLeast(0))
        line(R.string.report_vpn_duration_seconds, snapshot.tunnelDurationSeconds.coerceAtLeast(0))
        line(R.string.report_last_handshake_age_seconds, snapshot.handshakeAgeSeconds?.coerceAtLeast(0) ?: resolve(R.string.common_not_available, emptyArray()))
        line(R.string.report_wireguard_received_bytes, snapshot.receivedBytes.coerceAtLeast(0))
        line(R.string.report_wireguard_sent_bytes, snapshot.sentBytes.coerceAtLeast(0))
        line(R.string.report_receive_rate_bytes_second, snapshot.receiveRateBytesPerSecond.coerceAtLeast(0))
        line(R.string.report_send_rate_bytes_second, snapshot.sendRateBytesPerSecond.coerceAtLeast(0))
        line(R.string.report_ipv4_default_route, snapshot.ipv4DefaultRouteConfigured)
        line(R.string.report_ipv6_default_route, snapshot.ipv6DefaultRouteConfigured)
        append("\n").append(resolve(R.string.report_privacy_note, emptyArray()))
    }
}
