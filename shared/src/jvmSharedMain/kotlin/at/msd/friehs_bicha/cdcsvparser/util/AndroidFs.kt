package at.msd.friehs_bicha.cdcsvparser.util

import java.io.File
import java.io.RandomAccessFile
import kotlinx.io.files.Path

/** [PlatformFs] over java.io.File. */
object AndroidFs : PlatformFs {
    override fun lastModified(path: Path): Long = File(path.toString()).lastModified()

    override fun setLastModified(path: Path, epochMs: Long): Boolean = File(path.toString()).setLastModified(epochMs)

    override fun sync(path: Path) = RandomAccessFile(path.toString(), "rw").use { it.fd.sync() }

    /** Windows refuses to replace a file that a scanner or an indexer has open. */
    private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

    override fun waitForBusyFile(attempt: Int): Boolean = (isWindows && attempt <= BUSY_TRIES).also { if (it) Thread.sleep(BUSY_WAIT_MS) }

    private const val BUSY_TRIES = 5
    private const val BUSY_WAIT_MS = 200L
}

/** The same file as a kotlinx-io [Path], for the Android-only callers (sync, widget, screens). */
fun File.toKotlinxPath(): Path = Path(path)

/** The same file as a [File]. */
fun Path.toFile(): File = File(toString())

/** [Path.writeAtomic] for a [File]. */
fun File.writeAtomic(bytes: ByteArray) = toKotlinxPath().writeAtomic(bytes)

fun File.writeAtomic(text: String) = toKotlinxPath().writeAtomic(text)
