package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.io.files.Path
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.create
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.posix.O_RDONLY
import platform.posix.close
import platform.posix.fsync
import platform.posix.memcpy
import platform.posix.open

/** [PlatformFs] over NSFileManager. */
@OptIn(ExperimentalForeignApi::class)
object IosFs : PlatformFs {
    override fun lastModified(path: Path): Long {
        val attributes = NSFileManager.defaultManager.attributesOfItemAtPath(path.toString(), null)
        val date = attributes?.get(NSFileModificationDate) as? NSDate ?: return 0L
        return (date.timeIntervalSince1970 * 1000).toLong()
    }

    override fun setLastModified(path: Path, epochMs: Long): Boolean =
        NSFileManager.defaultManager.setAttributes(
            mapOf<Any?, Any?>(NSFileModificationDate to NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0)),
            path.toString(),
            null,
        )

    override fun sync(path: Path) {
        val fd = open(path.toString(), O_RDONLY)
        if (fd < 0) return
        fsync(fd)
        close(fd)
    }
}

@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}
