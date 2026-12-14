package at.msd.friehs_bicha.cdcsvparser.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The app's secrets (the price API keys, the LLM key, the cloud
 * password): one file, AES-GCM under a non-exportable AndroidKeyStore
 * key. Excluded from backups and device transfer - a restored phone asks
 * for them again (the key would not decrypt there anyway).
 */
object SecretStore {

    const val FILE = "app_secrets.bin"
    private const val KEY_ALIAS = "cdcsv_app_secrets_key"
    private const val TAG = "SecretStore"

    private val serializer = MapSerializer(String.serializer(), String.serializer())
    private val lock = Any()
    private var cache: MutableMap<String, String>? = null

    /** Where the secrets live and the key that seals them (test seams: the JVM has no Keystore). */
    internal var fileProvider: () -> File = { File(App.instance.filesDir, FILE) }
    internal var keyProvider: () -> SecretKey = ::keystoreKey

    fun get(key: String): String = synchronized(lock) { load()?.get(key).orEmpty() }

    /** Stores [value] under [key]; "" removes it. false = not written (the stored state is unchanged). */
    fun set(key: String, value: String): Boolean = synchronized(lock) {
        // Unread (the key is not available right now): a write would replace
        // every other secret with this one.
        val secrets = load()?.toMutableMap() ?: return@synchronized false
        if (value.isEmpty()) secrets.remove(key) else secrets[key] = value
        try {
            // Temp file + rename: a kill mid-write leaves the old file, not a truncated one.
            val target = file()
            val temp = File(target.parentFile, target.name + ".tmp")
            temp.writeBytes(CoreCipher.encrypt(deviceKey(), Json.encodeToString(serializer, secrets).toByteArray()))
            if (!temp.renameTo(target)) {
                temp.delete()
                throw IOException("rename failed")
            }
            cache = secrets
            true
        } catch (e: Exception) {
            FileLog.e(TAG, "Writing the secrets failed: ${e.javaClass.simpleName}")
            false
        }
    }

    /** Deletes the file and forgets the cached values (the full data wipe). */
    fun clear(): Boolean = synchronized(lock) {
        cache = mutableMapOf()
        file().delete()
    }

    /** Forgets the cached values: the next read decrypts the file again. */
    internal fun dropCache() = synchronized(lock) { cache = null }

    /** The stored secrets; null = not readable right now (the Keystore or the read failed - retried on the next call). */
    private fun load(): MutableMap<String, String>? {
        cache?.let { return it }
        val f = file()
        val loaded = if (!f.exists()) {
            mutableMapOf()
        } else {
            val (key, sealed) = try {
                deviceKey() to f.readBytes()
            } catch (e: Exception) {
                FileLog.w(TAG, "The secrets are not readable right now: ${e.javaClass.simpleName}")
                return null
            }
            try {
                Json.decodeFromString(serializer, String(CoreCipher.decrypt(key, sealed))).toMutableMap()
            } catch (e: Exception) {
                // Another device's file (the key never leaves the device) or a damaged one.
                FileLog.w(TAG, "The secrets file is not readable here: ${e.javaClass.simpleName}")
                mutableMapOf()
            }
        }
        cache = loaded
        return loaded
    }

    private fun file() = fileProvider()

    private fun deviceKey(): SecretKey = keyProvider()

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
                SecureRandom(),
            )
        }.generateKey()
    }
}
