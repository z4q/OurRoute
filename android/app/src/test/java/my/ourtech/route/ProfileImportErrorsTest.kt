package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileImportErrorsTest {
    @Test fun parserErrorWithPrivateKeyUsesSafeFallback() {
        val secret = "PrivateKey = never-show-this-value"
        val fallback = "Could not validate this profile."
        val message = ProfileImportErrors.safeMessage(IllegalArgumentException(secret), fallback)

        assertEquals(fallback, message)
        assertFalse(message.contains("never-show-this-value"))
    }

    @Test fun contextFreeErrorFormattingUsesTheProvidedSafeFallback() {
        val fallback = "Could not validate this profile."
        val error = TunnelConfig.MissingDns()
        assertNull(error.message)
        assertEquals(
            fallback,
            ProfileImportErrors.safeMessage(error, fallback)
        )
        assertFalse(ProfileImportErrors.safeMessage(error, fallback).contains("Add a DNS"))
    }
}
