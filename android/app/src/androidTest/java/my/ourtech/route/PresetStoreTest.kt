package my.ourtech.route

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PresetStoreTest {
    private lateinit var context: Context
    private lateinit var file: String
    private lateinit var alias: String
    private lateinit var store: PresetStore
    private lateinit var vault: ProfileVault

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val id = UUID.randomUUID().toString()
        file = "preset-test-$id.enc"
        alias = "preset-test-$id"
        vault = ProfileVault(context, file, alias)
        store = PresetStore(vault)
    }

    @After fun cleanUp() {
        listOf(file, "$file.bak", "$file.new").forEach { context.filesDir.resolve(it).delete() }
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
    }

    @Test fun savesReadsAndRemovesEncryptedRoutingPreset() {
        val packages = setOf("com.android.chrome", "com.example.game")
        val saved = store.save("Gaming", "profile-id", packages, "com.example.launcher", ApplicationRoutingMode.EXCLUDE_SELECTED, true, "🎮").single()
        assertEquals("Gaming", store.read().single().name)
        assertEquals(packages, store.read().single().packages)
        assertEquals("com.example.launcher", store.read().single().launchPackage)
        assertEquals(ApplicationRoutingMode.EXCLUDE_SELECTED, store.read().single().routingMode)
        assertEquals(true, store.read().single().autoReconnect)
        assertEquals("🎮", store.read().single().icon)
        assertEquals(emptyList<RoutingPreset>(), store.remove(saved.id))
    }

    @Test fun rejectsPresetLaunchTargetExcludedFromVpnRouting() {
        assertThrows(IllegalArgumentException::class.java) {
            store.save("Gaming", "profile-id", setOf("com.example.game"), "com.example.game", ApplicationRoutingMode.EXCLUDE_SELECTED)
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.save("Gaming", "profile-id", setOf("com.example.game"), "com.example.other", ApplicationRoutingMode.INCLUDE_SELECTED)
        }
        assertEquals(
            ApplicationRoutingMode.ALL_APPS,
            store.save("All traffic", "profile-id", emptySet(), "com.example.game", ApplicationRoutingMode.ALL_APPS).single().routingMode
        )
    }

    @Test fun supportsRenameDuplicateAndEdit() {
        val original = store.save("Travel", "profile-id", setOf("com.example.app")).single()
        val renamed = store.rename(original.id, "Work").single()
        assertEquals("Work", renamed.name)
        val duplicate = store.duplicate(original.id).last()
        assertEquals("Work copy", duplicate.name)
        assertTrue(duplicate.id != renamed.id)
        val edited = duplicate.copy(packages = setOf("com.example.app", "com.example.other"), routingMode = ApplicationRoutingMode.EXCLUDE_SELECTED, autoReconnect = true)
        assertEquals(edited, store.edit(edited).last())
    }

    @Test fun migratesVersionOnePresetsToIncludeSelectedDefaults() {
        val json = """{"format":"ourroute-presets","version":1,"presets":[{"id":"p1","name":"Old","profile":"profile-id","packages":["com.example.app"],"launch":null}]}"""
        vault.save(json)
        val migrated = store.read().single()
        assertEquals(ApplicationRoutingMode.INCLUDE_SELECTED, migrated.routingMode)
        assertEquals(true, migrated.autoReconnect)
        store.rename(migrated.id, "Migrated")
        assertEquals("Migrated", store.read().single().name)
    }
}
