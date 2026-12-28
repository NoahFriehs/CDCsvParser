package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Keep no data on this device" holds only while every file writer is known:
 * a new one lands here and has to be sorted. A writer of the user's data goes
 * through a gate that asks [LocalData]; the others write none of it.
 */
class FileWritersTest {

    private val gated = setOf(
        "Fs.kt", "SessionFiles.kt", "ImportDispatch.kt", "MappingHost.kt", "CoreCloud.kt",   // import files
        "SaveHistory.kt",   // nothing is kept, and both wipes drop it
        "FullCopy.kt",   // neither made nor opened while no data is kept
        "PreferenceStore.kt", "LogFileWriter.kt", "FileLog.kt",
        "WidgetStore.kt", "MonthWidgetStore.kt",
        "SyncStore.kt",   // its rows: no sync runs in this mode; the sources and their key are settings
    )

    /** Public prices and pictures, secrets, trimming what is already there, the user's own export target. */
    private val noUserData = setOf(
        "AssetValue.kt", "AssetLogos.kt", "CryptoPricesCryptoCompare.kt", "FundHoldings.kt", "SeriesCacheFile.kt",
        "CcDeepLedger.kt", "StockPrices.kt", "SecretStore.kt", "LogTrim.kt", "AndroidFs.kt", "ScreenServices.android.kt",
        "AndroidPreferences.kt",   // clears the legacy store
    )

    @Test
    fun everyFileWriterIsSorted() {
        val writes = Regex("""\.(writeText|writeBytes|appendText|writeAtomic|outputStream|openOutputStream)\(|openFileOutput|FileOutputStream|\.sink\(|\.edit \{""")
        val roots = listOf("../shared/src/commonMain/kotlin", "../shared/src/androidMain/kotlin", "../app/src/main/java").map(::File)
        roots.forEach { assertTrue("$it", it.isDirectory) }
        val writers = roots.flatMap { it.walk() }
            .filter { it.extension == "kt" && it.readLines().any { line -> writes.containsMatchIn(line) && "import " !in line } }
            .map { it.name }.toSet()
        assertEquals(emptySet<String>(), writers - gated - noUserData)
    }
}
