package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionConsentPolicyTest {
    @Test fun currentTermsAreRequiredBeforeAppListConsent() {
        assertEquals(
            ConnectionConsentRequirement.TERMS,
            ConnectionConsentPolicy.requirement(
                termsAccepted = false,
                appInventoryConsentAccepted = false
            )
        )
        assertEquals(
            ConnectionConsentRequirement.TERMS,
            ConnectionConsentPolicy.requirement(
                termsAccepted = false,
                appInventoryConsentAccepted = true
            )
        )
    }

    @Test fun appListConsentIsRequiredAfterCurrentTerms() {
        assertEquals(
            ConnectionConsentRequirement.APP_INVENTORY,
            ConnectionConsentPolicy.requirement(
                termsAccepted = true,
                appInventoryConsentAccepted = false
            )
        )
    }

    @Test fun acceptedCurrentTermsAndAppListNoticeAllowConnection() {
        assertEquals(
            ConnectionConsentRequirement.NONE,
            ConnectionConsentPolicy.requirement(
                termsAccepted = true,
                appInventoryConsentAccepted = true
            )
        )
    }
}
