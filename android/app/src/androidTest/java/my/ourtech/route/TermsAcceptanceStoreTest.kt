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
class TermsAcceptanceStoreTest {
    @Test fun acceptanceAndTimestampPersistAcrossStoreInstances() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferenceName = "terms-test-${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
        try {
            val firstInstall = TermsAcceptanceStore(preferences, currentVersion = 4)
            assertFalse(firstInstall.hasAcceptedCurrentVersion())
            assertTrue(firstInstall.accept(acceptedAtMillis = 1_800_000_000_000L))

            val afterRestart = TermsAcceptanceStore(preferences, currentVersion = 4)
            assertTrue(afterRestart.hasAcceptedCurrentVersion())
            assertEquals(4, afterRestart.acceptedVersion())
            assertEquals(1_800_000_000_000L, afterRestart.acceptedAtMillis())
        } finally {
            context.deleteSharedPreferences(preferenceName)
        }
    }

    @Test fun aNewTermsVersionRequiresAcceptanceAgain() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferenceName = "terms-test-${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
        try {
            assertTrue(TermsAcceptanceStore(preferences, currentVersion = 1).accept(123L))
            val updatedTerms = TermsAcceptanceStore(preferences, currentVersion = 2)
            assertFalse(updatedTerms.hasAcceptedCurrentVersion())
            assertEquals(1, updatedTerms.acceptedVersion())
            assertTrue(updatedTerms.accept(456L))
            assertTrue(TermsAcceptanceStore(preferences, currentVersion = 2).hasAcceptedCurrentVersion())
        } finally {
            context.deleteSharedPreferences(preferenceName)
        }
    }

    @Test fun versionOneAcceptanceDoesNotAuthorizeNewVersionTwoTerms() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferenceName = "terms-test-${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
        try {
            assertEquals(2, TermsAndConditions.CURRENT_VERSION)
            assertTrue(TermsAcceptanceStore(preferences, currentVersion = 1).accept(123L))
            assertFalse(TermsAcceptanceStore(preferences).hasAcceptedCurrentVersion())
            assertEquals(1, TermsAcceptanceStore(preferences).acceptedVersion())
        } finally {
            context.deleteSharedPreferences(preferenceName)
        }
    }
}
