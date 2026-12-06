package my.ourtech.route

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Describes the default network Android assigns to the OurRoute app process. */
internal enum class DiagnosticAppNetworkPath { VPN, DIRECT, NO_NETWORK, UNKNOWN }

internal object DiagnosticAppNetworkPathPolicy {
    fun current(context: Context): DiagnosticAppNetworkPath {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val activeNetwork = connectivity.activeNetwork
        val vpnTransport = activeNetwork?.let { network ->
            connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
        return classify(activeNetworkAvailable = activeNetwork != null, vpnTransport = vpnTransport)
    }

    fun classify(activeNetworkAvailable: Boolean, vpnTransport: Boolean?): DiagnosticAppNetworkPath = when {
        !activeNetworkAvailable -> DiagnosticAppNetworkPath.NO_NETWORK
        vpnTransport == null -> DiagnosticAppNetworkPath.UNKNOWN
        vpnTransport -> DiagnosticAppNetworkPath.VPN
        else -> DiagnosticAppNetworkPath.DIRECT
    }

    fun messageResource(path: DiagnosticAppNetworkPath): Int = when (path) {
        DiagnosticAppNetworkPath.VPN -> R.string.diagnostic_ourroute_path_vpn
        DiagnosticAppNetworkPath.DIRECT -> R.string.diagnostic_ourroute_path_direct
        DiagnosticAppNetworkPath.NO_NETWORK -> R.string.diagnostic_ourroute_path_no_network
        DiagnosticAppNetworkPath.UNKNOWN -> R.string.diagnostic_ourroute_path_unknown
    }
}
