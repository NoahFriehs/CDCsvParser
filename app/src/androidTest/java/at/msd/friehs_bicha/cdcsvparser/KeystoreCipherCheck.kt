package at.msd.friehs_bicha.cdcsvparser

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import at.msd.friehs_bicha.cdcsvparser.util.SecretStore
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.KeyGenerator

/**
 * The AndroidKeyStore keys (the cloud's keystore model, the Kraken key file)
 * go through [CoreCipher]: a real keystore key must encrypt and decrypt, and
 * so must the password model's key on the device's crypto provider.
 */
@RunWith(AndroidJUnit4::class)
class KeystoreCipherCheck {

    private val alias = "cdcsv_cipher_check"

    @After
    fun dropKey() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
    }

    @Test
    fun aKeystoreKeyRoundTrips() {
        val key = KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
                SecureRandom(),
            )
        }.generateKey()
        val plain = "kraken key".toByteArray()
        assertArrayEquals(plain, CoreCipher.decrypt(key, CoreCipher.encrypt(key, plain)))
    }

    @Test
    fun theCloudKeystoreKeyRoundTrips() {
        val key = CoreCipher.getOrCreateKeystoreKey()
        assertNotNull(key)
        val plain = "cloud document".toByteArray()
        assertArrayEquals(plain, CoreCipher.decrypt(key!!, CoreCipher.encrypt(key, plain)))
    }

    @Test
    fun theSecretsFileRoundTrips() {
        assertTrue(SecretStore.set("cipher_check", "secret value"))
        SecretStore.dropCache()
        assertEquals("secret value", SecretStore.get("cipher_check"))
        assertTrue(SecretStore.set("cipher_check", ""))
        SecretStore.dropCache()
        assertEquals("", SecretStore.get("cipher_check"))
    }

    @Test
    fun aPasswordKeyRoundTrips() {
        val key = CoreCipher.derivePasswordKey("password", CoreCipher.randomKdfSalt(), 1_000)
        val plain = "cloud document".toByteArray()
        val blob = CoreCipher.encrypt(key, plain)
        assertArrayEquals(plain, CoreCipher.decrypt(key, blob))
    }
}
