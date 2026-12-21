package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.io.files.Path
import javax.crypto.SecretKey
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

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
    private val lock = SynchronizedObject()
    private var cache: MutableMap<String, String>? = null

    /** Where the secrets live and the key that seals them (test seams: the JVM has no Keystore). */
    internal var fileProvider: () -> Path = { Path(AppDirs.filesDir, FILE) }
    internal var keyProvider: () -> SecretKey = ::keystoreKey

    fun get(key: String): String = synchronized(lock) { load()?.get(key).orEmpty() }

    /** Stores [value] under [key]; "" removes it. false = not written (the stored state is unchanged). */
    fun set(key: String, value: String): Boolean = synchronized(lock) {
        // Unread (the key is not available right now): a write would replace
        // every other secret with this one.
        val secrets = load()?.toMutableMap() ?: return@synchronized false
        if (value.isEmpty()) secrets.remove(key) else secrets[key] = value
        try {
            file().writeAtomic(CoreCipher.encrypt(deviceKey(), Json.encodeToString(serializer, secrets).toByteArray()))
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

    private fun keystoreKey(): SecretKey = CoreCipher.keystoreKey(KEY_ALIAS)
}
