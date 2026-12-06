package my.ourtech.route

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HandshakeResponseBenchmarkStoreTest {
    private lateinit var context: Context
    private lateinit var fileName: String
    private lateinit var alias: String
    private lateinit var store: HandshakeResponseBenchmarkStore

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val id = UUID.randomUUID().toString()
        fileName = "handshake-benchmark-test-$id.enc"
        alias = "handshake-benchmark-test-$id"
        store = HandshakeResponseBenchmarkStore(ProfileVault(context, fileName, alias))
    }

    @After fun cleanUp() {
        listOf(fileName, "$fileName.bak", "$fileName.new").forEach { context.filesDir.resolve(it).delete() }
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
    }

    @Test fun encryptedHistoryPersistsAndCanBeRemovedPerProfile() {
        store.record("profile-a", 420L)
        store.record("profile-a", 610L)
        store.record("profile-b", 300L)
        assertEquals(listOf(420L, 610L), store.read().getValue("profile-a").samplesMs)
        assertEquals(515L, store.read().getValue("profile-a").medianMs)
        assertEquals(mapOf("profile-b" to HandshakeResponseSeries(listOf(300L))), store.remove("profile-a"))
    }
}
