package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionRestorePolicyTest {
    @Test fun activityCanRestartAnIdleSavedConnectionAfterProcessDeath() {
        assertEquals(
            true,
            ConnectionRestorePolicy.shouldAttemptFromActivity(
                desired = true,
                busy = false,
                connected = false,
                state = Connection.State.DISCONNECTED
            )
        )
    }

    @Test fun activityRestoreSkipsWhenConnectionIsAbsentBusyOrAlreadyActive() {
        assertEquals(
            false,
            ConnectionRestorePolicy.shouldAttemptFromActivity(
                desired = false, busy = false, connected = false, state = Connection.State.DISCONNECTED
            )
        )
        assertEquals(
            false,
            ConnectionRestorePolicy.shouldAttemptFromActivity(
                desired = true, busy = true, connected = false, state = Connection.State.CONNECTING
            )
        )
        assertEquals(
            false,
            ConnectionRestorePolicy.shouldAttemptFromActivity(
                desired = true, busy = false, connected = true, state = Connection.State.CONNECTED
            )
        )
    }

    @Test fun activityRestoreDoesNotRaceAnExistingRecoveryOrHandshake() {
        listOf(
            Connection.State.CONNECTING,
            Connection.State.AWAITING_HANDSHAKE,
            Connection.State.CONNECTED,
            Connection.State.DEGRADED,
            Connection.State.RECONNECTING
        ).forEach { state ->
            assertEquals(
                false,
                ConnectionRestorePolicy.shouldAttemptFromActivity(
                    desired = true, busy = false, connected = false, state = state
                )
            )
        }
    }

    @Test fun currentTermsAreRequiredBeforeRestoringSavedTunnel() {
        assertEquals(
            ConnectionRestoreDecision.TERMS_REQUIRED,
            ConnectionRestorePolicy.decide(termsAccepted = false, appInventoryConsentAccepted = true, desired = true, automaticReconnect = true)
        )
    }

    @Test fun appInventoryConsentIsRequiredBeforeRestoringSavedTunnel() {
        assertEquals(
            ConnectionRestoreDecision.APP_INVENTORY_CONSENT_REQUIRED,
            ConnectionRestorePolicy.decide(termsAccepted = true, appInventoryConsentAccepted = false, desired = true, automaticReconnect = true)
        )
    }

    @Test fun missingAppInventoryConsentTakesPriorityOverAnAlreadyActiveRestoreRequest() {
        assertEquals(
            ConnectionRestoreDecision.APP_INVENTORY_CONSENT_REQUIRED,
            ConnectionRestorePolicy.decide(
                termsAccepted = true,
                appInventoryConsentAccepted = false,
                desired = true,
                automaticReconnect = true,
                connected = true
            )
        )
    }

    @Test fun automaticRecoveryPreferenceBlocksRestore() {
        assertEquals(
            ConnectionRestoreDecision.AUTOMATIC_RECONNECT_DISABLED,
            ConnectionRestorePolicy.decide(termsAccepted = true, appInventoryConsentAccepted = true, desired = true, automaticReconnect = false)
        )
    }

    @Test fun activeConnectionOrOperationIsNotStoppedWhenAutomaticReconnectIsDisabled() {
        assertEquals(
            ConnectionRestoreDecision.ALREADY_ACTIVE,
            ConnectionRestorePolicy.decide(
                termsAccepted = true,
                appInventoryConsentAccepted = true,
                desired = true,
                automaticReconnect = false,
                busy = true
            )
        )
        assertEquals(
            ConnectionRestoreDecision.ALREADY_ACTIVE,
            ConnectionRestorePolicy.decide(
                termsAccepted = true,
                appInventoryConsentAccepted = true,
                desired = true,
                automaticReconnect = false,
                connected = true
            )
        )
    }

    @Test fun acceptedDesiredConnectionCanRestore() {
        assertEquals(
            ConnectionRestoreDecision.RESTORE,
            ConnectionRestorePolicy.decide(termsAccepted = true, appInventoryConsentAccepted = true, desired = true, automaticReconnect = true)
        )
    }

    @Test fun existingConnectionAndMissingRequestKeepTheirPriorSkipSemantics() {
        assertEquals(
            ConnectionRestoreDecision.ALREADY_ACTIVE,
            ConnectionRestorePolicy.decide(termsAccepted = true, appInventoryConsentAccepted = true, desired = false, automaticReconnect = true, connected = true)
        )
        assertEquals(
            ConnectionRestoreDecision.NO_SAVED_CONNECTION,
            ConnectionRestorePolicy.decide(termsAccepted = true, appInventoryConsentAccepted = true, desired = false, automaticReconnect = true)
        )
    }
}
