package my.ourtech.route

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppInventoryConsentStoreTest {
    @Test fun explicitConsentAndTimestampPersistAcrossStoreInstances() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "app-inventory-consent-${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            val first = AppInventoryConsentStore(preferences, currentVersion = 2)
            assertFalse(first.hasAcceptedCurrentVersion())
            assertTrue(first.accept(acceptedAtMillis = 1_800_000_000_000L))

            val afterRestart = AppInventoryConsentStore(preferences, currentVersion = 2)
            assertTrue(afterRestart.hasAcceptedCurrentVersion())
            assertEquals(2, afterRestart.acceptedVersion())
            assertEquals(1_800_000_000_000L, afterRestart.acceptedAtMillis())
            assertFalse(AppInventoryConsentStore(preferences, currentVersion = 3).hasAcceptedCurrentVersion())
            assertTrue(afterRestart.revoke())
            assertFalse(AppInventoryConsentStore(preferences, currentVersion = 2).hasAcceptedCurrentVersion())
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}
