package my.ourtech.route

/** Resolves which installed packages actually use the tunnel for a routing mode. */
internal object ApplicationRoutingPolicy {
    fun requiresBroadRoutingConfirmation(mode: ApplicationRoutingMode): Boolean =
        mode != ApplicationRoutingMode.INCLUDE_SELECTED

    fun routedPackages(
        allPackages: Set<String>,
        configuredPackages: Set<String>,
        mode: ApplicationRoutingMode
    ): Set<String> = when (mode) {
        ApplicationRoutingMode.INCLUDE_SELECTED -> allPackages intersect configuredPackages
        ApplicationRoutingMode.EXCLUDE_SELECTED -> allPackages - configuredPackages
        ApplicationRoutingMode.ALL_APPS -> allPackages
    }

    fun isRouted(packageName: String, configuredPackages: Set<String>, mode: ApplicationRoutingMode): Boolean = when (mode) {
        ApplicationRoutingMode.INCLUDE_SELECTED -> packageName in configuredPackages
        ApplicationRoutingMode.EXCLUDE_SELECTED -> packageName !in configuredPackages
        ApplicationRoutingMode.ALL_APPS -> true
    }
}
