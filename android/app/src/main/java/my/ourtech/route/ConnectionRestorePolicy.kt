package my.ourtech.route

internal enum class ConnectionRestoreDecision {
    TERMS_REQUIRED,
    APP_INVENTORY_CONSENT_REQUIRED,
    NO_SAVED_CONNECTION,
    AUTOMATIC_RECONNECT_DISABLED,
    ALREADY_ACTIVE,
    RESTORE
}

/** Pure decision gate shared by service restoration and deterministic tests. */
internal object ConnectionRestorePolicy {
    fun shouldAttemptFromActivity(
        desired: Boolean,
        busy: Boolean,
        connected: Boolean,
        state: Connection.State
    ): Boolean = desired && !busy && !connected && (
        state == Connection.State.DISCONNECTED ||
            state == Connection.State.INTERRUPTED ||
            state == Connection.State.CONNECTION_FAILED
        )

    fun decide(
        termsAccepted: Boolean,
        appInventoryConsentAccepted: Boolean,
        desired: Boolean,
        automaticReconnect: Boolean,
        busy: Boolean = false,
        connected: Boolean = false
    ): ConnectionRestoreDecision = when (
        ConnectionConsentPolicy.requirement(termsAccepted, appInventoryConsentAccepted)
    ) {
        ConnectionConsentRequirement.TERMS -> ConnectionRestoreDecision.TERMS_REQUIRED
        ConnectionConsentRequirement.APP_INVENTORY -> ConnectionRestoreDecision.APP_INVENTORY_CONSENT_REQUIRED
        ConnectionConsentRequirement.NONE -> when {
            busy || connected -> ConnectionRestoreDecision.ALREADY_ACTIVE
            !desired -> ConnectionRestoreDecision.NO_SAVED_CONNECTION
            !automaticReconnect -> ConnectionRestoreDecision.AUTOMATIC_RECONNECT_DISABLED
            else -> ConnectionRestoreDecision.RESTORE
        }
    }
}
