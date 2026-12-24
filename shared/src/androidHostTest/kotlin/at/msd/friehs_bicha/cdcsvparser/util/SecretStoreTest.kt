package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.io.files.Path
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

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
    private var openFails = false

    @Before
    fun setUp() {
        dir = Path(kotlin.io.path.createTempDirectory("secrets").toString())
        SecretStore.fileProvider = { Path(dir, SecretStore.FILE) }
        SecretStore.cipherProvider = {
            if (keyFails) throw KeyStoreException("keystore not ready")
            AesGcmCipher(key) { openFails }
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

    /** The Keystore hands out the key, then refuses the operation for now (its backend is busy). */
    @Test
    fun aBusyKeystoreInsideTheDecryptNeverWipesTheOtherSecrets() {
        assertTrue(SecretStore.set("cg_key", "abc"))
        SecretStore.dropCache()
        openFails = true
        assertEquals("", SecretStore.get("cg_key"))
        openFails = false
        SecretStore.set("llm_key", "k")

        SecretStore.dropCache()
        assertEquals("abc", SecretStore.get("cg_key"))
        assertEquals("k", SecretStore.get("llm_key"))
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

/** AES-GCM under [key], IV first: the app's cipher needs the Android Keystore. */
private class AesGcmCipher(private val key: SecretKey, private val busy: () -> Boolean = { false }) : SecretCipher {
    override fun seal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        return c.iv + c.doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray {
        if (busy()) throw ProviderException("backend busy")
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, IV_BYTES))
        return try {
            c.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        } catch (e: AEADBadTagException) {
            throw UnreadableSecretException("not this key's", e)
        }
    }

    private companion object {
        const val IV_BYTES = 12
    }
}
