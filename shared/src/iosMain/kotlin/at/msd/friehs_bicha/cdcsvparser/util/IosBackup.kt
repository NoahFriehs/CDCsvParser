package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.core.DataWipe
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.files.Path
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.UIKit.UIApplicationDidEnterBackgroundNotification

/**
 * Keeps the logs and the re-downloadable caches out of the device backup;
 * the ledger, the imports and the settings stay in it.
 */
@OptIn(ExperimentalForeignApi::class)
internal object IosBackup {

    /** Relative to the app's files directory; a directory covers what is in it. */
    private val EXCLUDED = DataWipe.PRICE_CACHE_FILE_NAMES + listOf("log", "logos")

    /**
     * Marks the files now and whenever the app leaves the screen: the mark
     * sits on the file, and a cache written anew loses it.
     */
    fun start(files: Path) {
        exclude(files)
        NSNotificationCenter.defaultCenter.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, null) {
            exclude(files)
        }
    }

    fun exclude(files: Path) = EXCLUDED.map { Path(files, it) }.filter { it.exists() }.forEach { path ->
        val marked = NSURL.fileURLWithPath(path.toString()).setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
        if (!marked) FileLog.w("IosBackup", "${path.name} stays in the device backup: it could not be marked.")
    }
}
