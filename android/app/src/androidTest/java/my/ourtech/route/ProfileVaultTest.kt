package my.ourtech.route

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import java.security.KeyStore
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileVaultTest {
    private lateinit var context: Context
    private lateinit var fileName: String
    private lateinit var alias: String
    private lateinit var vault: ProfileVault

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val id = UUID.randomUUID().toString()
        fileName = "vault-test-$id.enc"
        alias = "vault-test-$id"
        vault = ProfileVault(context, fileName, alias)
    }
    @After fun cleanup() {
        context.filesDir.resolve(fileName).delete()
        context.filesDir.resolve("$fileName.bak").delete()
        context.filesDir.resolve("$fileName.new").delete()
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
    }
    @Test fun encryptsAndReadsProfile() {
        val content = "private fixture value"
        vault.save(content)
        assertFalse(context.filesDir.resolve(fileName).readBytes().toString(Charsets.ISO_8859_1).contains(content))
        assertEquals(content, vault.load())
    }
    @Test fun rejectsTamperedCiphertext() {
        vault.save("private fixture")
        val file = context.filesDir.resolve(fileName)
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        file.writeBytes(bytes)
        assertThrows(Exception::class.java) { vault.load() }
    }
    @Test fun recoversAtomicBackupWhenBaseIsMissing() {
        vault.save("recovered fixture")
        val base = context.filesDir.resolve(fileName)
        assertTrue(base.renameTo(context.filesDir.resolve("$fileName.bak")))
        assertEquals("recovered fixture", vault.load())
    }
    @Test fun missingProfileReturnsNull() { assertNull(vault.load()) }
}
