package my.ourtech.route

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileStoreTest {
    private lateinit var context: Context
    private lateinit var name: String
    private lateinit var alias: String
    private lateinit var vault: ProfileVault
    private lateinit var store: ProfileStore
    private val profile = """
        [Interface]
        PrivateKey = AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA=8=
        Address = 10.88.0.2/32
        DNS = 1.1.1.1
        [Peer]
        PublicKey = ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=
        Endpoint = 192.0.2.1:51820
        AllowedIPs = 0.0.0.0/0
    """.trimIndent()
    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val id = UUID.randomUUID().toString()
        name = "catalog-test-$id.enc"; alias = "catalog-test-$id"
        vault = ProfileVault(context, name, alias); store = ProfileStore(vault)
    }
    @After fun cleanup() {
        listOf(name, "$name.bak", "$name.new").forEach { context.filesDir.resolve(it).delete() }
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
    }
    @Test fun importsSelectsRenamesAndRemoves() {
        val first = store.add("Home", profile).activeId!!
        val second = store.add("Office", profile.replace("10.88.0.2", "10.88.0.3")).activeId!!
        assertEquals(2, store.read().profiles.size)
        assertEquals("Home", store.select(first).active?.name)
        assertEquals("Updated", store.rename(first, " Updated ").active?.name)
        assertEquals(second, store.remove(first).activeId)
        assertNull(store.remove(second).activeId)
    }
    @Test fun previousSingleProfileIsRetainedOnNewImport() {
        vault.save(profile)
        assertEquals(profile, store.read().active?.config)
        val updated = store.add("New", profile.replace("10.88.0.2", "10.88.0.3"))
        assertEquals(2, updated.profiles.size)
        assertEquals("Imported profile", store.read().profiles.first().name)
    }
    @Test fun previouslySavedUnsupportedProfileCanBeReplaced() {
        vault.save(profile.replace("DNS = 1.1.1.1\n", ""))
        val old = store.read().activeId!!
        val catalog = store.add("Safe", profile)
        assertEquals(2, catalog.profiles.size)
        assertEquals("Safe", store.remove(old).active?.name)
    }

    @Test fun invalidImportDoesNotReplaceExistingProfile() {
        val before = store.add("Keep", profile)
        assertThrows(Exception::class.java) { store.add("Bad", "[Interface]") }
        assertEquals(before, store.read())
    }

    @Test fun duplicateConfigurationIsRejectedWithExistingProfileForReview() {
        val original = store.add("Keep", profile).active!!
        val reformatted = profile.replace("DNS = 1.1.1.1", "DNS=1.1.1.1")
        val duplicate = assertThrows(DuplicateProfileException::class.java) { store.add("Copy", reformatted) }
        assertEquals(original.id, duplicate.existing.id)
        assertEquals(1, store.read().profiles.size)
    }
}
