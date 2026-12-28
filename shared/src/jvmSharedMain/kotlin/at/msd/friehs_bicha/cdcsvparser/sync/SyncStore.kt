package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.SecretCipher
import at.msd.friehs_bicha.cdcsvparser.util.UnreadableSecretException
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import at.msd.friehs_bicha.cdcsvparser.core.SYNC_FILE_PREFIX

/**
 * The connected sources and their sync state (`sync_state.json`), and the
 * Kraken key (`sync_secret.bin`, sealed by the platform's [cipherProvider] -
 * it never leaves this device: excluded from backups, copies and the cloud
 * document). Synced rows land in history files named
 * [FILE_PREFIX]..., which the model keeps next to the user's own imports.
 */
object SyncStore {

    const val FILE_PREFIX = SYNC_FILE_PREFIX
    const val STATE_FILE = "sync_state.json"
    const val SECRET_FILE = "sync_secret.bin"
    /** The device key Android seals the Kraken key with. */
    const val KEY_ALIAS = "cdcsv_sync_key"

    /** No cursor of its own yet. */
    const val SHARED = -1L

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
        /** Kraken: the newest synced ledger time; ETH: the newest block of the internal transfers. */
        val cursor2: Long = 0,
        /** ETH: the newest block of the token transfers; [SHARED] = [cursor] stood for them too (an older source). */
        val cursorTokens: Long = SHARED,
        /** Kraken: an unfinished first pass over a long trade history (older rows still to fetch). */
        val backfill: Backfill? = null,
        /** Kraken: the same for the ledger. */
        val backfill2: Backfill? = null,
        val lastSyncMs: Long = 0,
        val lastAdded: Int = 0,
        val error: String? = null,
        /** What the last sync left out (a `PARTIAL_...` code of [ChainSync] / [KrakenSync]). */
        val partial: String? = null,
        /** Names a chain source's file after its address; empty = named after [id] (an older source). */
        val fileKey: String = "",
        /** Files with stored rows no import has read yet: kept, since the process may end in between. */
        val toImport: List<String> = emptyList(),
        /** The set of history files it was read beside; see [ReplacedException]. */
        @Transient internal val fileSet: Int = 0,
    ) {
        /** The history files this source writes. */
        val files: List<String>
            get() = when (kind) {
                Kind.KRAKEN -> listOf("${FILE_PREFIX}kraken-trades.csv", "${FILE_PREFIX}kraken-ledger.csv")
                else -> listOf("$FILE_PREFIX${kind.name.lowercase()}-${fileKey.ifEmpty { id }}.csv")
            }

        /** Kraken: one account. Chains: the same address or key, however it is written. */
        fun isSame(kind: Kind, address: String): Boolean =
            this.kind == kind && ChainApi.addressKey(kind, this.address) == ChainApi.addressKey(kind, address)
    }

    /**
     * A pass that stopped early: the next sync continues below [end]
     * (epoch s, inclusive), and once it is complete the cursor moves to
     * [top], the newest row the first pass fetched.
     */
    @Serializable
    data class Backfill(val end: Long, val top: Long)

    @Serializable
    data class KrakenKey(val key: String, val secret: String)

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    /** Counts the times other history files took the place of these (under [lock]). */
    private var fileSet = 0

    /** The files are being exchanged right now (under [lock]). */
    private var closed = false

    /**
     * The history files a sync works on were replaced (a full copy was opened,
     * the stored data went): its rows and its cursor belong to the ones before.
     * The sync ends; the files are not its to delete.
     */
    class ReplacedException : Exception("the history files were replaced")

    private fun checkCurrent(source: Source) {
        if (closed || source.fileSet != fileSet) throw ReplacedException()
    }

    /** Whether [source] was read beside the history files that are in place now. */
    fun isCurrent(source: Source): Boolean = synchronized(lock) { !closed && source.fileSet == fileSet }

    /** Ends every running sync before other files take the place of these; nothing is written until [reopen]. */
    fun close() = synchronized(lock) {
        closed = true
        fileSet++
        Unit
    }

    /** [startOver] = other files are in place now: every source fetches from the beginning. */
    fun reopen(startOver: Boolean) = synchronized(lock) {
        // What was read while it was closed saw neither set of files whole.
        fileSet++
        closed = false
        if (startOver) forgetProgress()
    }

    private fun dir() = File(AppDirs.filesDir.toString())

    fun sources(): List<Source> = synchronized(lock) {
        val f = File(dir(), STATE_FILE)
        if (!f.exists()) return emptyList()
        runCatching { json.decodeFromString(ListSerializer(Source.serializer()), f.readText()) }.getOrDefault(emptyList())
            .map { it.copy(fileSet = fileSet) }
    }

    fun save(sources: List<Source>) = synchronized(lock) {
        File(dir(), STATE_FILE).writeAtomic(json.encodeToString(ListSerializer(Source.serializer()), sources))
    }

    fun update(id: String, change: (Source) -> Source) = synchronized(lock) {
        save(sources().map { if (it.id == id) change(it) else it })
    }

    /** [update] by a running sync. @throws ReplacedException */
    fun update(source: Source, change: (Source) -> Source) = synchronized(lock) {
        checkCurrent(source)
        update(source.id, change)
    }

    /**
     * Connects [source]; false = its address is connected already (a second
     * source would book every coin twice). The file is named after the
     * address: rows a restored phone still has are continued, not doubled.
     */
    fun add(source: Source): Boolean = synchronized(lock) {
        val all = sources()
        if (all.any { it.isSame(source.kind, source.address) }) return false
        val key = if (source.kind == Kind.KRAKEN) "" else hash("${source.kind}:${ChainApi.addressKey(source.kind, source.address)}")
        save(all + source.copy(fileKey = key))
        true
    }

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(6).joinToString("") { "%02x".format(it) }

    /** [source] as stored now; a history file the user deleted is read from the beginning again. */
    fun resumed(source: Source): Source = synchronized(lock) {
        if (closed) throw ReplacedException()
        val now = sources().firstOrNull { it.id == source.id } ?: return source
        val missing = now.files.map { !File(dir(), it).exists() }
        var next = now
        if (missing.first()) next = next.copy(cursor = 0, cursorTokens = SHARED, backfill = null)
        // A chain source keeps both cursors over its one file.
        if (missing.last()) next = next.copy(cursor2 = 0, backfill2 = null)
        next = next.copy(toImport = next.toImport.filterNot { missing[now.files.indexOf(it)] })
        if (next != now) update(now.id) { next }
        next
    }

    /** Every source fetches from the beginning again (its history files are gone); a running sync ends. */
    fun forgetProgress() = synchronized(lock) {
        fileSet++
        val all = sources()
        if (all.isNotEmpty()) save(all.map { it.copy(cursor = 0, cursor2 = 0, cursorTokens = SHARED, backfill = null, backfill2 = null, lastAdded = 0, toImport = emptyList()) })
    }

    /** Every source fetches from the beginning again; the stored rows no import has read stay noted. */
    fun resetCursors() = synchronized(lock) {
        val all = sources()
        if (all.isNotEmpty()) save(all.map { it.copy(cursor = 0, cursor2 = 0, cursorTokens = SHARED, backfill = null, backfill2 = null) })
    }

    /** Removes [id], its history files and (for Kraken) the key. */
    fun remove(id: String) {
        synchronized(lock) {
            val source = sources().firstOrNull { it.id == id } ?: return
            save(sources().filter { it.id != id })
            deleteFiles(source)
            if (source.kind == Kind.KRAKEN) File(dir(), SECRET_FILE).delete()
        }
    }

    /** Deletes [source]'s history files, unless others took their place: a copy's bear the same names. */
    fun deleteFiles(source: Source) = synchronized(lock) {
        if (isCurrent(source)) source.files.forEach { File(dir(), it).delete() }
    }

    /** false = not stored: the Keystore or the disk did not answer. */
    fun saveKrakenKey(key: KrakenKey): Boolean {
        return runCatching {
            val blob = cipherProvider().seal(json.encodeToString(KrakenKey.serializer(), key).toByteArray())
            File(dir(), SECRET_FILE).writeAtomic(blob)
        }.onFailure { FileLog.w("SyncStore", "The Kraken key was not stored: ${it::class.simpleName}") }.isSuccess
    }

    /** null = there is none that can be read again; throws [KeyBusyException]. */
    fun krakenKey(): KrakenKey? {
        val f = File(dir(), SECRET_FILE)
        if (!f.exists()) return null
        val plain = try {
            cipherProvider().open(f.readBytes())
        } catch (e: UnreadableSecretException) {
            return null
        } catch (e: Exception) {
            throw KeyBusyException(e)
        }
        return runCatching { json.decodeFromString(KrakenKey.serializer(), String(plain)) }.getOrNull()
    }

    /** The Keystore did not answer this time: the stored key is fine. */
    class KeyBusyException(cause: Throwable) : Exception(cause)

    /** The cipher of the secret file: the platform sets its own at start; it throws while the device key is not available. */
    var cipherProvider: () -> SecretCipher = { throw IllegalStateException("No secret cipher on this platform") }

    /** For a wipe: the sources, their progress and the Kraken key; false = a file is still there. */
    fun deleteState(): Boolean = synchronized(lock) {
        listOf(STATE_FILE, SECRET_FILE).map { File(dir(), it) }.onEach { it.delete() }.none { it.exists() }
    }

    /**
     * [appendRows] for a file of [source], noted as still to import.
     * A source removed meanwhile gets nothing: its successor may use the
     * same file. @throws ReplacedException
     */
    fun store(
        source: Source,
        fileName: String,
        header: String,
        rows: List<String>,
        idOf: (String) -> String = ::firstField,
    ): Int = synchronized(lock) {
        checkCurrent(source)
        if (sources().none { it.id == source.id }) return 0
        val known = knownIds(fileName, idOf)
        if (rows.all { idOf(it) in known }) return 0
        // Noted first: a kill in between costs one needless import, never a row.
        update(source.id) { it.copy(toImport = (it.toImport + fileName).distinct()) }
        appendRows(fileName, header, rows, idOf)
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
        // Replaced as a whole: a kill during an append would leave half a line.
        val before = if (f.exists()) f.readText() else header
        f.writeAtomic(before.removeSuffix("\n") + "\n" + fresh.joinToString("\n", postfix = "\n"))
        fresh.size
    }

    /** The ids ([idOf]) of the rows [fileName] already holds. */
    fun knownIds(fileName: String, idOf: (String) -> String): Set<String> = synchronized(lock) {
        val f = File(dir(), fileName)
        if (!f.exists()) emptySet() else f.readLines().drop(1).map(idOf).toHashSet()
    }

    internal fun firstField(line: String): String = line.substringBefore(',').trim('"')
}
