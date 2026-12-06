package my.ourtech.route

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Describes Android's reported physical network separately from a VPN transport. */
internal object NetworkTypeLabel {
    enum class Kind { UNAVAILABLE, VPN_UNDERLAY, VPN_UNDERLAY_UNAVAILABLE, WIFI, CELLULAR, ETHERNET, BLUETOOTH, OTHER }

    fun classify(
        available: Boolean = true,
        isVpn: Boolean,
        wifi: Boolean,
        cellular: Boolean,
        ethernet: Boolean,
        bluetooth: Boolean,
        vpnUnderlayAvailable: Boolean = false
    ): Kind = when {
        !available -> Kind.UNAVAILABLE
        isVpn && vpnUnderlayAvailable -> Kind.VPN_UNDERLAY
        isVpn -> Kind.VPN_UNDERLAY_UNAVAILABLE
        wifi -> Kind.WIFI
        cellular -> Kind.CELLULAR
        ethernet -> Kind.ETHERNET
        bluetooth -> Kind.BLUETOOTH
        else -> Kind.OTHER
    }

    fun from(context: Context): String {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
        val vpn = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        // Android documents that activeNetworkInfo returns the active VPN's
        // underlying network when the VPN agent reports one. This API is
        // deprecated but remains the public one-call underlay type query.
        @Suppress("DEPRECATION")
        val underlyingType = if (vpn) when (manager.activeNetworkInfo?.type) {
            ConnectivityManager.TYPE_WIFI -> context.getString(R.string.network_wifi)
            ConnectivityManager.TYPE_MOBILE -> context.getString(R.string.network_cellular)
            ConnectivityManager.TYPE_ETHERNET -> context.getString(R.string.network_ethernet)
            else -> null
        } else null
        val kind = classify(
            available = capabilities != null,
            isVpn = vpn,
            wifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
            cellular = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true,
            ethernet = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true,
            bluetooth = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) == true,
            vpnUnderlayAvailable = underlyingType != null
        )
        return when (kind) {
            Kind.UNAVAILABLE -> context.getString(R.string.network_unavailable)
            Kind.VPN_UNDERLAY -> context.getString(R.string.network_vpn_underlay, underlyingType)
            Kind.VPN_UNDERLAY_UNAVAILABLE -> context.getString(R.string.network_vpn_underlay_unavailable)
            Kind.WIFI -> context.getString(R.string.network_wifi)
            Kind.CELLULAR -> context.getString(R.string.network_cellular)
            Kind.ETHERNET -> context.getString(R.string.network_ethernet)
            Kind.BLUETOOTH -> context.getString(R.string.network_bluetooth)
            Kind.OTHER -> context.getString(R.string.network_other)
        }
    }
}
