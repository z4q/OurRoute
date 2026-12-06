package my.ourtech.route

import com.wireguard.config.Config
import com.wireguard.config.InetAddresses
import java.io.ByteArrayInputStream
import java.net.Inet4Address
import java.net.Inet6Address

/** Build a restricted configuration; an empty allowlist would route every app. */
object TunnelConfig {
    open class UnsupportedProfile(val messageResId: Int) : IllegalArgumentException()
    class MissingDns : UnsupportedProfile(R.string.profile_error_missing_dns)

    fun validateProfile(profile: String): Config {
        val initial = Config.parse(ByteArrayInputStream(profile.toByteArray(Charsets.UTF_8)))
        if (initial.peers.isEmpty()) throw UnsupportedProfile(R.string.profile_error_missing_peer)
        if (initial.`interface`.includedApplications.isNotEmpty() || initial.`interface`.excludedApplications.isNotEmpty()) {
            throw UnsupportedProfile(R.string.profile_error_app_rules)
        }
        val addresses = initial.`interface`.addresses
        if (addresses.isEmpty()) throw UnsupportedProfile(R.string.profile_error_missing_address)
        val routes = initial.peers.flatMap { it.allowedIps }
        val dns = initial.`interface`.dnsServers
        // Android falls back to the default network's DNS if none is configured.
        if (dns.isEmpty()) throw MissingDns()
        // Adding an address, DNS server, or route enables that IP family. Every
        // enabled family needs a default route, or unmatched traffic may bypass.
        val ipv4Enabled = addresses.any { it.address is Inet4Address } || routes.any { it.address is Inet4Address } || dns.any { it is Inet4Address }
        val ipv6Enabled = addresses.any { it.address is Inet6Address } || routes.any { it.address is Inet6Address } || dns.any { it is Inet6Address }
        if (ipv4Enabled && routes.none { it.address is Inet4Address && it.mask == 0 }) {
            throw UnsupportedProfile(R.string.profile_error_ipv4_default)
        }
        if (ipv6Enabled && routes.none { it.address is Inet6Address && it.mask == 0 }) {
            throw UnsupportedProfile(R.string.profile_error_ipv6_default)
        }
        return initial
    }

    /** Add an explicitly chosen resolver without silently using the local network's DNS. */
    fun withDns(profile: String, resolver: String): String {
        val initial = Config.parse(ByteArrayInputStream(profile.toByteArray(Charsets.UTF_8)))
        require(initial.`interface`.dnsServers.isEmpty()) { "This profile already has a DNS server." }
        val address = try { InetAddresses.parse(resolver.trim()).hostAddress }
        catch (_: Exception) { throw UnsupportedProfile(R.string.profile_error_dns_invalid) }
        val normalized = initial.toWgQuickString()
        val updated = normalized.replaceFirst("[Interface]\n", "[Interface]\nDNS = $address\n")
        check(updated != normalized) { "Invalid interface section." }
        validateProfile(updated)
        return updated
    }

    fun forApps(profile: String, packages: Set<String>): Config = forRoutingMode(profile, packages, ApplicationRoutingMode.INCLUDE_SELECTED)

    fun forRoutingMode(profile: String, packages: Set<String>, mode: ApplicationRoutingMode): Config {
        require(packages.all { it.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) }) { "Invalid app identifier." }
        if (mode == ApplicationRoutingMode.INCLUDE_SELECTED) require(packages.isNotEmpty()) { "Select at least one app before connecting." }
        val initial = validateProfile(profile)
        val normalized = initial.toWgQuickString()
        val routingRule = when (mode) {
            ApplicationRoutingMode.INCLUDE_SELECTED -> "IncludedApplications = ${packages.sorted().joinToString(", ")}\n"
            ApplicationRoutingMode.EXCLUDE_SELECTED -> packages.takeIf { it.isNotEmpty() }?.let { "ExcludedApplications = ${it.sorted().joinToString(", ")}\n" }.orEmpty()
            ApplicationRoutingMode.ALL_APPS -> ""
        }
        if (routingRule.isEmpty()) return initial
        val updated = normalized.replaceFirst("[Interface]\n", "[Interface]\n$routingRule")
        check(updated != normalized) { "Invalid interface section." }
        return Config.parse(ByteArrayInputStream(updated.toByteArray(Charsets.UTF_8)))
    }
}
