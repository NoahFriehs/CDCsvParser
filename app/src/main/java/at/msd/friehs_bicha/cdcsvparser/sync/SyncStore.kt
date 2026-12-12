package at.msd.friehs_bicha.cdcsvparser.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The connected sources and their sync state (`sync_state.json`), and the
 * Kraken key (`sync_secret.bin`, AES-GCM under a non-exportable
 * AndroidKeyStore key - it never leaves this device: excluded from backups
 * and from the cloud document). Synced rows land in history files named
 * [FILE_PREFIX]..., which the model keeps next to the user's own imports.
 */
object SyncStore {

    const val FILE_PREFIX = "sync-"
    const val STATE_FILE = "sync_state.json"
    const val SECRET_FILE = "sync_secret.bin"
    private const val KEY_ALIAS = "cdcsv_sync_key"

    enum class Kind { KRAKEN, BTC, ETH, BCH }

    @Serializable
    data class Source(
        val id: String,
        val kind: Kind,
        val label: String,
        /** A chain source's address or xpub; empty for Kraken. */
        val address: String = "",
        /** Kraken: the newest synced trade time (epoch s); BTC / BCH: the newest synced block time; ETH: the newest block number. */
        val cursor: Long = 0,
        /** Kraken: the newest synced ledger time. */
        val cursor2: Long = 0,
        /** Kraken: an unfinished first pass over a long trade history (older rows still to fetch). */
        val backfill: Backfill? = null,
        /** Kraken: the same for the ledger. */
        val backfill2: Backfill? = null,
        val lastSyncMs: Long = 0,
        val lastAdded: Int = 0,
        val error: String? = null,
        /** The last sync stopped at a bound ([ChainSync.PARTIAL_ADDRESSES] / [ChainSync.PARTIAL_LISTING]). */
        val partial: String? = null,
    ) {
        /** The history files this source writes. */
        val files: List<String>
            get() = when (kind) {
                Kind.KRAKEN -> listOf("${FILE_PREFIX}kraken-trades.csv", "${FILE_PREFIX}kraken-ledger.csv")
                else -> listOf("$FILE_PREFIX${kind.name.lowercase()}-$id.csv")
            }
    }

    /**
     * A pass that hit the page cap: the next sync continues below [end]
     * (epoch s, inclusive), and once it is complete the cursor moves to
     * [top], the newest row the capped pass fetched.
     */
    @Serializable
    data class Backfill(val end: Long, val top: Long)

    @Serializable
    data class KrakenKey(val key: String, val secret: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private fun dir() = App.instance.filesDir

    fun sources(): List<Source> = synchronized(lock) {
        val f = File(dir(), STATE_FILE)
        if (!f.exists()) return emptyList()
        runCatching { json.decodeFromString(ListSerializer(Source.serializer()), f.readText()) }.getOrDefault(emptyList())
    }

    fun save(sources: List<Source>) = synchronized(lock) {
        val target = File(dir(), STATE_FILE)
        val tmp = File(dir(), "$STATE_FILE.tmp")
        tmp.writeText(json.encodeToString(ListSerializer(Source.serializer()), sources))
        if (!tmp.renameTo(target)) tmp.delete()
    }

    fun update(id: String, change: (Source) -> Source) = synchronized(lock) {
        save(sources().map { if (it.id == id) change(it) else it })
    }

    fun add(source: Source) = synchronized(lock) { save(sources().filter { it.id != source.id } + source) }

    /** Removes [id], its history files and (for Kraken) the key. */
    fun remove(id: String) = synchronized(lock) {
        val source = sources().firstOrNull { it.id == id } ?: return
        save(sources().filter { it.id != id })
        deleteFiles(source)
        if (source.kind == Kind.KRAKEN) File(dir(), SECRET_FILE).delete()
    }

    /** Deletes [source]'s history files. */
    fun deleteFiles(source: Source) = synchronized(lock) {
        source.files.forEach { File(dir(), it).delete() }
    }

    fun saveKrakenKey(key: KrakenKey) {
        val blob = CoreCipher.encrypt(deviceKey(), json.encodeToString(KrakenKey.serializer(), key).toByteArray())
        File(dir(), SECRET_FILE).writeBytes(blob)
    }

    fun krakenKey(): KrakenKey? {
        val f = File(dir(), SECRET_FILE)
        if (!f.exists()) return null
        return runCatching {
            json.decodeFromString(KrakenKey.serializer(), String(CoreCipher.decrypt(deviceKey(), f.readBytes())))
        }.getOrNull()
    }

    private fun deviceKey(): SecretKey {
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

    /**
     * Appends [rows] (export lines) to [fileName] under [header], skipping
     * rows whose id ([idOf], default the first field) the file already
     * holds. Returns how many were new.
     */
    fun appendRows(
        fileName: String,
        header: String,
        rows: List<String>,
        idOf: (String) -> String = ::firstField,
    ): Int = synchronized(lock) {
        val f = File(dir(), fileName)
        val existing = if (f.exists()) f.readLines().drop(1).map(idOf).toHashSet() else hashSetOf()
        val fresh = rows.filter { idOf(it) !in existing }.distinctBy(idOf)
        if (fresh.isEmpty()) return 0
        if (!f.exists()) f.writeText(header + "\n")
        f.appendText(fresh.joinToString("\n", postfix = "\n"))
        fresh.size
    }

    /** The ids ([idOf]) of the rows [fileName] already holds. */
    fun knownIds(fileName: String, idOf: (String) -> String): Set<String> = synchronized(lock) {
        val f = File(dir(), fileName)
        if (!f.exists()) emptySet() else f.readLines().drop(1).map(idOf).toHashSet()
    }

    internal fun firstField(line: String): String = line.substringBefore(',').trim('"')
}
