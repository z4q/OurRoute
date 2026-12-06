package my.ourtech.route

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticReportTest {
    @Test fun reportContainsStatusButOmitsIdentifiersAndConfigurationSecrets() {
        val report = DiagnosticReport.render(
            SanitizedDiagnosticSnapshot(
                appVersion = "0.2.0", androidApi = 36, state = "connected", networkType = "Wi-Fi",
                appNetworkPath = "VPN network assigned to OurRoute",
                routingMode = ApplicationRoutingMode.INCLUDE_SELECTED, selectedAppCount = 1,
                tunnelDurationSeconds = 20, handshakeAgeSeconds = 2, receivedBytes = 100,
                sentBytes = 25, receiveRateBytesPerSecond = 15, sendRateBytesPerSecond = 2,
                ipv4DefaultRouteConfigured = true, ipv6DefaultRouteConfigured = false
            )
        ) { id, args ->
            when (id) {
                R.string.report_title -> "OurRoute Android diagnostic report"
                R.string.report_app_version -> "App version: ${args[0]}"
                R.string.report_android_api -> "Android API: ${args[0]}"
                R.string.report_connection_state -> "Connection state: ${args[0]}"
                R.string.report_underlying_network -> "Underlying network: ${args[0]}"
                R.string.report_ourroute_app_path -> "OurRoute app path: ${args[0]}"
                R.string.routing_mode_include -> "Include selected apps"
                R.string.report_routing_mode -> "Routing mode: ${args[0]}"
                R.string.report_selected_app_count -> "Selected app count: ${args[0]}"
                R.string.report_vpn_duration_seconds -> "VPN duration seconds: ${args[0]}"
                R.string.report_last_handshake_age_seconds -> "Last handshake age seconds: ${args[0]}"
                R.string.report_wireguard_received_bytes -> "WireGuard received bytes: ${args[0]}"
                R.string.report_wireguard_sent_bytes -> "WireGuard sent bytes: ${args[0]}"
                R.string.report_receive_rate_bytes_second -> "Receive rate bytes/second: ${args[0]}"
                R.string.report_send_rate_bytes_second -> "Send rate bytes/second: ${args[0]}"
                R.string.report_ipv4_default_route -> "IPv4 default route configured: ${args[0]}"
                R.string.report_ipv6_default_route -> "IPv6 default route configured: ${args[0]}"
                else -> "This report omits private configuration details."
            }
        }
        assertTrue(report.contains("Connection state: connected"))
        assertTrue(report.contains("Selected app count: 1"))
        assertTrue(report.contains("IPv4 default route configured: true"))
        assertTrue(report.contains("OurRoute app path: VPN network assigned to OurRoute"))
        assertFalse(report.contains("PrivateKey"))
        assertFalse(report.contains("192.0.2.1"))
        assertFalse(report.contains("com.example"))
        assertFalse(report.contains("1.1.1.1"))
    }
}
