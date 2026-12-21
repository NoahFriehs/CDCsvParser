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
}

// The file operations the app does, over kotlinx-io. Shaped like
// java.io.File's: a failed delete / list answers false / null, not a throw.

private val fs = SystemFileSystem
private val platform: PlatformFs = platformFs

fun Path.exists(): Boolean = fs.exists(this)

val Path.isFile: Boolean get() = fs.metadataOrNull(this)?.isRegularFile == true

val Path.isDirectory: Boolean get() = fs.metadataOrNull(this)?.isDirectory == true

/** Size in bytes; 0 for a missing file. */
fun Path.length(): Long = fs.metadataOrNull(this)?.size ?: 0L

fun Path.lastModified(): Long = platform.lastModified(this)

fun Path.setLastModified(epochMs: Long): Boolean = platform.setLastModified(this, epochMs)

/** Deletes a file or an empty directory; false when it was missing or could not go. */
fun Path.delete(): Boolean {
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

/** The directory's entries; null when this is no directory. */
fun Path.listFiles(): List<Path>? = if (isDirectory) runCatching { fs.list(this).toList() }.getOrNull() else null

fun Path.mkdirs() = fs.createDirectories(this, mustCreate = false)

fun Path.readBytes(): ByteArray = fs.source(this).buffered().use { it.readByteArray() }

fun Path.readText(): String = fs.source(this).buffered().use { it.readString() }

fun Path.readLines(): List<String> = readLines(fs.source(this))

/** The lines of [source] (no trailing empty one); the source is closed however the read ends. */
internal fun readLines(source: RawSource): List<String> =
    source.buffered().use { it.readString() }.lines().let { if (it.lastOrNull() == "") it.dropLast(1) else it }

fun Path.writeBytes(bytes: ByteArray) = fs.sink(this).buffered().use { it.write(bytes) }

fun Path.writeText(text: String) = fs.sink(this).buffered().use { it.writeString(text) }

fun Path.appendText(text: String) = fs.sink(this, append = true).buffered().use { it.writeString(text) }

/**
 * Replaces this file with [bytes] through a temp file in the same
 * directory: a kill mid-write leaves the old file, never a truncated one.
 * Throws when the write fails (the old file is then untouched).
 */
fun Path.writeAtomic(bytes: ByteArray) {
    val dir = parent ?: throw IOException("no directory: $this")
    val tmp = Path(dir, "$name.${Random.nextLong().toULong()}.tmp")
    try {
        tmp.writeBytes(bytes)
        fs.atomicMove(tmp, this)
    } finally {
        tmp.delete()
    }
}

fun Path.writeAtomic(text: String) = writeAtomic(text.encodeToByteArray())

/** [block] over the file's lines, read lazily (a large file is not loaded whole). */
fun <T> Path.useLines(block: (Sequence<String>) -> T): T =
    fs.source(this).buffered().use { source -> block(generateSequence { source.readLine() }) }
