package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.random.Random
import kotlinx.io.IOException
import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.io.readLine
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.concurrent.Volatile

/** The app's private directories; set once at process start. */
object AppDirs {
    @Volatile private var files: Path? = null

    fun init(filesDir: Path) {
        files = filesDir
    }

    /** False before [init]: no app yet (a JVM test), so no stored settings or secrets either. */
    val ready: Boolean get() = files != null

    /** The app-private files directory; throws before [init] (a JVM test without an app). */
    val filesDir: Path get() = files ?: throw IllegalStateException("AppDirs not initialized")
}

/** What the platform file API has and kotlinx-io lacks. */
interface PlatformFs {
    /** Last write time in epoch ms; 0 for a missing file. */
    fun lastModified(path: Path): Long
    fun setLastModified(path: Path, epochMs: Long): Boolean

    /** Returns once the file's bytes are on the disk. */
    fun sync(path: Path)

    /** After the [attempt]th failed move: true, after a short wait, where another program may hold a file for a moment. */
    fun waitForBusyFile(attempt: Int): Boolean = false
}

// The file operations the app does, over kotlinx-io. Shaped like
// java.io.File's: a failed delete / list answers false / null, not a throw.

private val fs = SystemFileSystem
private val platform: PlatformFs = platformFs

// An import file the user does not want on the disk lives in [SessionFiles]:
// each helper asks there first.

private fun source(path: Path): RawSource = if (SessionFiles.holds(path)) SessionFiles.source(path) else fs.source(path)

fun Path.exists(): Boolean = if (SessionFiles.holds(this)) SessionFiles.exists(this) else fs.exists(this)

val Path.isFile: Boolean
    get() = if (SessionFiles.holds(this)) SessionFiles.exists(this) else fs.metadataOrNull(this)?.isRegularFile == true

val Path.isDirectory: Boolean get() = fs.metadataOrNull(this)?.isDirectory == true

/** Size in bytes; 0 for a missing file. */
fun Path.length(): Long =
    if (SessionFiles.holds(this)) SessionFiles.length(this) else fs.metadataOrNull(this)?.size ?: 0L

fun Path.lastModified(): Long =
    if (SessionFiles.holds(this)) SessionFiles.lastModified(this) else platform.lastModified(this)

fun Path.setLastModified(epochMs: Long): Boolean =
    if (SessionFiles.holds(this)) SessionFiles.setLastModified(this, epochMs) else platform.setLastModified(this, epochMs)

/** Deletes a file or an empty directory; false when it was missing or could not go. */
fun Path.delete(): Boolean {
    if (SessionFiles.holds(this)) return SessionFiles.delete(this)
    if (!exists()) return false
    return try {
        fs.delete(this, mustExist = false)
        true
    } catch (e: IOException) {
        false
    }
}

/** Deletes a directory with everything in it; true when nothing is left. */
fun Path.deleteRecursively(): Boolean {
    if (isDirectory) listFiles()?.forEach { it.deleteRecursively() }
    delete()
    return !exists()
}

/** Moves the file to [target] in the same file system, over a file that is there; throws when it cannot. Never for an import file of a session without storage. */
fun Path.moveTo(target: Path) = whileBusy(platform::waitForBusyFile) { fs.atomicMove(this, target) }

/** The directory's entries; null when this is no directory. */
fun Path.listFiles(): List<Path>? =
    if (isDirectory) runCatching { SessionFiles.listed(this, fs.list(this).toList()) }.getOrNull() else null

fun Path.mkdirs() = fs.createDirectories(this, mustCreate = false)

fun Path.readBytes(): ByteArray = source(this).buffered().use { it.readByteArray() }

fun Path.readText(): String = source(this).buffered().use { it.readString() }

fun Path.readLines(): List<String> = readLines(source(this))

/** The lines of [source] (no trailing empty one); the source is closed however the read ends. */
internal fun readLines(source: RawSource): List<String> =
    source.buffered().use { it.readString() }.lines().let { if (it.lastOrNull() == "") it.dropLast(1) else it }

fun Path.writeBytes(bytes: ByteArray) =
    if (SessionFiles.holds(this)) SessionFiles.write(this, bytes) else fs.sink(this).buffered().use { it.write(bytes) }

fun Path.writeText(text: String) = writeBytes(text.encodeToByteArray())

fun Path.appendText(text: String) =
    if (SessionFiles.holds(this)) SessionFiles.append(this, text.encodeToByteArray())
    else fs.sink(this, append = true).buffered().use { it.writeString(text) }

/**
 * Replaces this file with [bytes] through a temp file in the same
 * directory: a kill mid-write leaves the old file, never a truncated one.
 * Throws when the write fails (the old file is then untouched).
 * [durable]: on the disk before the rename, so a power loss cannot leave an
 * empty file either. [tempDir]: another directory of the same file system for the temp file.
 */
fun Path.writeAtomic(bytes: ByteArray, tempDir: Path? = null, durable: Boolean = false) {
    if (SessionFiles.holds(this)) return SessionFiles.write(this, bytes)
    val dir = tempDir?.also { it.mkdirs() } ?: parent ?: throw IOException("no directory: $this")
    val tmp = Path(dir, "$name.${Random.nextLong().toULong()}$TEMP_SUFFIX")
    try {
        tmp.writeBytes(bytes)
        if (durable) platform.sync(tmp)
        tmp.moveTo(this)
    } finally {
        tmp.delete()
    }
}

/** [move], tried again as long as [wait] says so; the last failure is thrown. */
internal fun whileBusy(wait: (attempt: Int) -> Boolean, move: () -> Unit) {
    var attempt = 1
    while (true) {
        try {
            return move()
        } catch (e: IOException) {
            if (!wait(attempt++)) throw e
        }
    }
}

/** How a temp file of [writeAtomic] ends. */
const val TEMP_SUFFIX = ".tmp"

/** Deletes the temp files a killed write left in this directory (call it before anything writes). */
fun Path.sweepTempFiles(): Int = listFiles().orEmpty().count { it.isFile && it.name.endsWith(TEMP_SUFFIX) && it.delete() }

fun Path.writeAtomic(text: String) = writeAtomic(text.encodeToByteArray())

/** [block] over the file's lines, read lazily (a large file is not loaded whole). */
fun <T> Path.useLines(block: (Sequence<String>) -> T): T =
    source(this).buffered().use { source -> block(generateSequence { source.readLine() }) }
