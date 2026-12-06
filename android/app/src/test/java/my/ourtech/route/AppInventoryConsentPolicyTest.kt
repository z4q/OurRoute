package my.ourtech.route

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInventoryConsentPolicyTest {
    @Test fun appInventoryConsentIsVersionedAndRequiresATimestamp() {
        val version = AppInventoryConsentStore.CURRENT_VERSION
        assertFalse(AppInventoryConsentPolicy.isAccepted(version - 1, 100L, version))
        assertFalse(AppInventoryConsentPolicy.isAccepted(version, 0L, version))
        assertTrue(AppInventoryConsentPolicy.isAccepted(version, 100L, version))
        assertFalse(AppInventoryConsentPolicy.isAccepted(version, 100L, version + 1))
    }

}
