package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.io.files.Path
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
    const val TEMP_DIR = "secrets_tmp"
    /** The device key the app's cipher seals with. */
    const val KEY_ALIAS = "cdcsv_app_secrets_key"
    private const val TAG = "SecretStore"

    private val serializer = MapSerializer(String.serializer(), String.serializer())
    private val lock = SynchronizedObject()
    private var cache: MutableMap<String, String>? = null

    /**
     * Where the secrets live and the cipher that seals them: the app sets the
     * platform's cipher at start (tests a JVM one). The provider throws while
     * the device key is not available.
     */
    internal var fileProvider: () -> Path = { Path(AppDirs.filesDir, FILE) }
    var cipherProvider: () -> SecretCipher = { throw IllegalStateException("No secret cipher on this platform") }

    fun get(key: String): String = synchronized(lock) { load()?.get(key).orEmpty() }

    /** Stores [value] under [key]; "" removes it. false = not written (the stored state is unchanged). */
    fun set(key: String, value: String): Boolean = synchronized(lock) {
        // Unread (the key is not available right now): a write would replace
        // every other secret with this one.
        val secrets = load()?.toMutableMap() ?: return@synchronized false
        if (value.isEmpty()) secrets.remove(key) else secrets[key] = value
        try {
            val file = file()
            // A killed write leaves its temp file: in a folder the backup rules exclude.
            file.writeAtomic(
                cipher().seal(Json.encodeToString(serializer, secrets).encodeToByteArray()),
                tempDir = file.parent?.let { Path(it, TEMP_DIR) },
                durable = true,
            )
            cache = secrets
            true
        } catch (e: Exception) {
            FileLog.e(TAG, "Writing the secrets failed: ${e::class.simpleName}")
            false
        }
    }

    /** Deletes the file and forgets the cached values (the full data wipe); true when no file is left. */
    fun clear(): Boolean = synchronized(lock) {
        cache = mutableMapOf()
        file().let { it.delete() || !it.exists() }
    }

    /** Forgets the cached values: the next read decrypts the file again. */
    fun dropCache() = synchronized(lock) { cache = null }

    /** The stored secrets; null = not readable right now (the Keystore or the read failed - retried on the next call). */
    private fun load(): MutableMap<String, String>? {
        cache?.let { return it }
        val f = file()
        val loaded = if (!f.exists()) {
            mutableMapOf()
        } else {
            val plain = try {
                cipher().open(f.readBytes())
            } catch (e: UnreadableSecretException) {
                // Another device's file (the key never leaves the device) or a damaged one.
                FileLog.w(TAG, "The secrets file is not readable here: ${e.message}")
                null
            } catch (e: Exception) {
                FileLog.w(TAG, "The secrets are not readable right now: ${e::class.simpleName}")
                return null
            }
            try {
                plain?.let { Json.decodeFromString(serializer, it.decodeToString()).toMutableMap() } ?: mutableMapOf()
            } catch (e: IllegalArgumentException) {
                FileLog.w(TAG, "The secrets file is damaged: ${e::class.simpleName}")
                mutableMapOf()
            }
        }
        cache = loaded
        return loaded
    }

    private fun file() = fileProvider()

    private fun cipher(): SecretCipher = cipherProvider()
}

/** Seals and opens the secrets file under a key that never leaves the device. */
interface SecretCipher {
    fun seal(plain: ByteArray): ByteArray

    /**
     * Throws [UnreadableSecretException] when [sealed] is not this key's
     * (another device's file, a damaged one): it is replaced. Any other
     * exception means "not now" and leaves the file alone.
     */
    fun open(sealed: ByteArray): ByteArray
}

/** The sealed bytes can never be opened with this device's key. */
class UnreadableSecretException(message: String, cause: Throwable? = null) : Exception(message, cause)
