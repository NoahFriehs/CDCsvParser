package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.io.Buffer
import kotlinx.io.RawSource
import kotlinx.io.files.FileNotFoundException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * The import files while the user keeps no data on the device: held in memory
 * until the process ends. The model is built from them again (a second file
 * added, new rates), so they cannot simply be dropped after the import. The
 * path helpers of this package ask here first, so no caller knows about it.
 */
internal object SessionFiles {
    private class Entry(val bytes: ByteArray, val modified: Long)

    private val files = ConcurrentMap<String, Entry>()

    /** True when [path] is an import file and must not touch the disk. */
    fun holds(path: Path): Boolean = !LocalData.keeps && isImportFile(path)

    private fun isImportFile(path: Path): Boolean =
        path.name.endsWith(".csv") && AppDirs.ready && path.parent?.toString() == AppDirs.filesDir.toString()

    fun exists(path: Path): Boolean = files[path.toString()] != null

    fun length(path: Path): Long = files[path.toString()]?.bytes?.size?.toLong() ?: 0L

    fun lastModified(path: Path): Long = files[path.toString()]?.modified ?: 0L

    fun setLastModified(path: Path, epochMs: Long): Boolean {
        val entry = files[path.toString()] ?: return false
        files[path.toString()] = Entry(entry.bytes, epochMs)
        return true
    }

    fun delete(path: Path): Boolean = files.remove(path.toString()) != null

    fun source(path: Path): RawSource {
        val entry = files[path.toString()] ?: throw FileNotFoundException("not in this session: ${path.name}")
        return Buffer().apply { write(entry.bytes) }
    }

    fun write(path: Path, bytes: ByteArray) {
        files[path.toString()] = Entry(bytes, nowMs())
    }

    fun append(path: Path, bytes: ByteArray) =
        write(path, (files[path.toString()]?.bytes ?: ByteArray(0)) + bytes)

    /** What a listing of [dir] shows: its entries on the disk, the import files from here. */
    fun listed(dir: Path, onDisk: List<Path>): List<Path> =
        if (LocalData.keeps || !AppDirs.ready || dir.toString() != AppDirs.filesDir.toString()) onDisk
        else onDisk.filterNot(::isImportFile) + files.keys.map { Path(it) }

    /** The import files on the disk; null when the directory cannot be listed. */
    private fun onDisk(): List<Path>? =
        runCatching { SystemFileSystem.list(AppDirs.filesDir).filter(::isImportFile) }.getOrNull()

    /** Reads the stored import files in; the caller then switches [LocalData] and deletes them. */
    fun takeOver() = onDisk().orEmpty().forEach { files[it.toString()] = Entry(it.readBytes(), it.lastModified()) }

    /** Deletes the import files on the disk; true when none is left. */
    fun deleteFromDisk(): Boolean {
        onDisk()?.forEach { path -> runCatching { SystemFileSystem.delete(path, mustExist = false) } }
        return onDisk()?.isEmpty() ?: false
    }

    /** Writes the session's files back (data is kept again); throws when the disk refuses. */
    fun giveBack() {
        LocalData.set(true)
        try {
            files.keys.toList().forEach { name ->
                val entry = files[name] ?: return@forEach
                val path = Path(name)
                path.writeAtomic(entry.bytes)
                path.setLastModified(entry.modified)
            }
            files.clear()
        } catch (e: kotlinx.io.IOException) {
            LocalData.set(false)
            throw e
        }
    }

    /** Drops the session's files (delete all data). */
    fun clear() = files.clear()
}
