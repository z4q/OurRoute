package my.ourtech.route

/** Shared consent gate for every path that can establish or restore a VPN. */
internal enum class ConnectionConsentRequirement {
    NONE,
    TERMS,
    APP_INVENTORY
}

internal object ConnectionConsentPolicy {
    fun requirement(
        termsAccepted: Boolean,
        appInventoryConsentAccepted: Boolean
    ): ConnectionConsentRequirement = when {
        !termsAccepted -> ConnectionConsentRequirement.TERMS
        !appInventoryConsentAccepted -> ConnectionConsentRequirement.APP_INVENTORY
        else -> ConnectionConsentRequirement.NONE
    }
}
