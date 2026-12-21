package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.io.files.Path
import java.security.KeyStoreException
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The secrets file under a key that is briefly unavailable: one failed
 * read must not turn into an empty store that the next write saves over
 * the API keys and the cloud password. A file this device cannot decrypt
 * at all (another device's, a damaged one) is still replaced.
 */
class SecretStoreTest {

    private lateinit var dir: Path
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }.generateKey()
    private var keyFails = false

    @Before
    fun setUp() {
        dir = Path(kotlin.io.path.createTempDirectory("secrets").toString())
        SecretStore.fileProvider = { Path(dir, SecretStore.FILE) }
        SecretStore.cipherProvider = {
            if (keyFails) throw KeyStoreException("keystore not ready")
            KeystoreSecretCipher(key)
        }
        SecretStore.dropCache()
    }

    @After
    fun tearDown() {
        SecretStore.dropCache()
        dir.deleteRecursively()
    }

    @Test
    fun aKeyOutageNeverWipesTheOtherSecrets() {
        assertTrue(SecretStore.set("cg_key", "abc"))
        assertTrue(SecretStore.set("cloud_password", "hunter2"))
        SecretStore.dropCache()

        keyFails = true
        assertEquals("", SecretStore.get("cg_key"))
        keyFails = false
        // The write after the failed read: refused or merged, never a store of one key.
        SecretStore.set("llm_key", "k")

        SecretStore.dropCache()
        assertEquals("abc", SecretStore.get("cg_key"))
        assertEquals("hunter2", SecretStore.get("cloud_password"))
    }

    @Test
    fun aFailedReadIsRetriedOnceTheKeyIsBack() {
        assertTrue(SecretStore.set("cloud_password", "hunter2"))
        SecretStore.dropCache()
        keyFails = true
        assertEquals("", SecretStore.get("cloud_password"))
        keyFails = false
        assertEquals("hunter2", SecretStore.get("cloud_password"))
    }

    @Test
    fun aWriteDuringTheOutageIsRefused() {
        assertTrue(SecretStore.set("cloud_password", "hunter2"))
        SecretStore.dropCache()
        keyFails = true
        assertFalse(SecretStore.set("llm_key", "k"))
    }

    @Test
    fun anUndecryptableFileIsReplaced() {
        Path(dir, SecretStore.FILE).writeBytes(ByteArray(64) { it.toByte() })
        assertEquals("", SecretStore.get("cloud_password"))
        assertTrue(SecretStore.set("cloud_password", "new"))
        SecretStore.dropCache()
        assertEquals("new", SecretStore.get("cloud_password"))
    }
}
