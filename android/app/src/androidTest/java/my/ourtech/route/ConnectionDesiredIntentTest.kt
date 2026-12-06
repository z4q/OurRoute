package my.ourtech.route

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectionDesiredIntentTest {
    @Test fun newConnectionIntentUsesSynchronousPreferenceCommit() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "new-connection-intent-test-${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

        try {
            assertEquals(true, Connection.persistDesiredConnectionIntent(preferences, desired = true))
            assertEquals(true, preferences.getBoolean("desired_connected", false))

            assertEquals(true, Connection.persistDesiredConnectionIntent(preferences, desired = false))
            assertEquals(false, preferences.getBoolean("desired_connected", true))
        } finally {
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun failedDisconnectPersistsObservedConnectionIntent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "disconnect-intent-test-${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val hadValue = preferences.contains("desired_connected")
        val previous = preferences.getBoolean("desired_connected", false)

        try {
            Connection.restoreDesiredIntentAfterDisconnectFailure(preferences, stillConnected = true)
            assertEquals(true, preferences.getBoolean("desired_connected", false))

            Connection.restoreDesiredIntentAfterDisconnectFailure(preferences, stillConnected = false)
            assertEquals(false, preferences.getBoolean("desired_connected", true))
        } finally {
            if (hadValue) {
                preferences.edit().putBoolean("desired_connected", previous).commit()
            } else {
                preferences.edit().remove("desired_connected").commit()
            }
            context.deleteSharedPreferences(name)
        }
    }
}
