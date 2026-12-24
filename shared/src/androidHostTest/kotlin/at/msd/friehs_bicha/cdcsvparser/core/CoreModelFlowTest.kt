package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.CoreCodec.Companion.RS
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import kotlinx.io.files.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Start, import and wipe over a scripted core: which rows and entries are left at the end. */
class CoreModelFlowTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Keeps a file's lines as its rows; "BAD" as a line = nothing readable. */
    private class ScriptedCore(private val saveDir: () -> File) : CoreNative {
        var rows = emptyList<String>()
        var sheet = emptyList<String>()
        var savedRows = emptyList<String>()
        var savedSheet = emptyList<String>()
        var saveReadable = true
        var held = emptyList<String>()
        var failedLines = 0
        val verbs = mutableListOf<String>()
        private var live = false

        override fun staticPrice(symbol: String) = 0.0

        private fun restore() {
            rows = if (saveReadable) savedRows else emptyList()
            sheet = savedSheet
        }

        override fun call(verb: String, payload: ByteArray): ByteArray? {
            verbs += verb
            val fields = payload.decodeToString().split(RS)
            return when (verb) {
                CoreCodec.INIT -> {
                    val known = live
                    live = true
                    if (!known && fields[1].isNotEmpty()) restore()
                    flag(known || (fields[1].isNotEmpty() && saveReadable && savedRows.isNotEmpty()))
                }
                CoreCodec.DETECT_MODE -> (if (OWN in fields) CoreModeMapper.toCoreMode(AppType.OwnExport) else CDC).toString()
                CoreCodec.INIT_WITH_DATA -> {
                    val lines = fields.drop(4)
                    if ("BAD" in lines) return flag(false).encodeToByteArray()
                    live = true
                    rows = lines.drop(1).takeWhile { it != MARKER }
                    if (sheet.isEmpty()) sheet = lines.dropWhile { it != MARKER }.drop(1)
                    flag(true)
                }
                CoreCodec.APPEND_WITH_DATA -> {
                    val lines = fields.drop(4)
                    if ("BAD" !in lines) rows = rows + lines.drop(1)
                    flag("BAD" !in lines)
                }
                CoreCodec.LOAD -> "OK".also { restore() }
                CoreCodec.SAVE -> {
                    savedRows = rows
                    savedSheet = sheet
                    saveDir().mkdirs()
                    File(saveDir(), "state").writeText("x")
                    flag(true)
                }
                CoreCodec.SHEET_SET -> flag(true).also { sheet = sheet + fields[0] }
                CoreCodec.GET_FAILED_LINES -> failedLines.toString()
                CoreCodec.GET_CURRENCIES -> list(held)
                CoreCodec.GET_MODES -> if (rows.isEmpty()) "0" else "1"
                CoreCodec.ALERT_CHECK -> list(listOf("FIRED;BUDGET;b1"))
                CoreCodec.GET_WALLETS -> "NULL"
                CoreCodec.CLEAR_ALL -> "OK".also { rows = emptyList() }
                else -> "0"
            }.encodeToByteArray()
        }

        private fun flag(value: Boolean) = if (value) "1" else "0"
        private fun list(items: List<String>) = (listOf("L", items.size.toString()) + items).joinToString(RS.toString())
    }

    private lateinit var core: ScriptedCore
    private lateinit var before: CoreCodec
    private val service get() = CoreService.instance

    @Before
    fun setUp() {
        PreferenceStore.resetForTest()
        PreferenceStore.applyLoaded(emptyMap())
        AppDirs.init(Path(tmp.root.path))
        core = ScriptedCore { File(tmp.root, "save") }
        before = CoreService.codec
        CoreService.codec = CoreCodec(core)
        CoreService.isCoreInitialized = true
        CoreService.isRunning = false
        CoreService.lastFailedLines = 0
    }

    @After
    fun tearDown() {
        settle()
        CoreService.codec = before
        CoreService.isCoreInitialized = false
        CoreService.isRunning = false
        PreferenceStore.resetForTest()
    }

    private fun file(name: String, vararg lines: String) = File(tmp.root, name).writeText(lines.joinToString("\n") + "\n")

    private fun saved(rows: List<String>, sheet: List<String> = emptyList(), readable: Boolean = true) {
        core.savedRows = rows
        core.savedSheet = sheet
        core.saveReadable = readable
        File(tmp.root, "save").mkdirs()
        File(tmp.root, "save/state").writeText("x")
    }

    /** The queued core jobs have run (each may queue one more). */
    private fun settle() = repeat(4) { CoreService.onCoreThread { } }

    private fun start() {
        service.dispatchFastStart()
        settle()
    }

    @Test
    fun aStartThatCannotReadOneFileAgainKeepsTheSavedModel() {
        file("a.csv", "h", "a1")
        file("b.csv", "h", "BAD")
        ImportPrefs.modelFiles = listOf("a.csv", "b.csv")
        saved(listOf("a1", "b1"))
        start()
        assertEquals(listOf("a1", "b1"), core.rows)
        assertEquals(listOf("a1", "b1"), core.savedRows)
        assertEquals(listOf("a.csv", "b.csv"), ImportPrefs.modelFiles)
    }

    @Test
    fun aStartFromTheOwnExportDoesNotBringDeletedEntriesBack() {
        file("own.csv", OWN, "r1", MARKER, "L;loan")
        ImportPrefs.modelFiles = listOf("own.csv")
        saved(listOf("r1"), sheet = emptyList())
        start()
        assertEquals(listOf("r1"), core.rows)
        assertEquals(emptyList<String>(), core.sheet)
    }

    @Test
    fun importingTheOwnExportStillBringsItsEntries() {
        file("own.csv", OWN, "r1", MARKER, "L;loan")
        CoreService.onCoreThread { service.handleImport(null, "own.csv", AppType.OwnExport.ordinal) }
        assertEquals(listOf("L;loan"), core.sheet)
    }

    @Test
    fun aStartWhoseSavedRowsAreDamagedRebuildsThemFromTheFiles() {
        file("a.csv", "h", "a1")
        ImportPrefs.modelFiles = listOf("a.csv")
        saved(listOf("a1"), sheet = listOf("L;loan"), readable = false)
        start()
        assertEquals(listOf("a1"), core.rows)
        assertEquals(listOf("L;loan"), core.sheet)
        assertTrue(CoreService.isRunning)
    }

    @Test
    fun aCombinedImportReportsItsUnreadableLines() {
        file("a.csv", "h", "a1")
        file("b.csv", "h", "b1")
        core.failedLines = 3
        CoreService.onCoreThread { service.parseCombinedSelection(listOf("a.csv", "b.csv"), 0) }
        assertEquals(6, CoreService.lastFailedLines)
    }

    @Test
    fun budgetAlertsFireWithoutAnyHeldCoin() {
        CoreService.isRunning = true
        core.held = emptyList()
        assertEquals(listOf("FIRED;BUDGET;b1"), CoreService.alertPass())
    }

    @Test
    fun anEntryAddedBeforeAnyImportIsStored() {
        assertTrue(CoreService.sheetUpsert("W;VWCE.DE"))
        assertEquals(listOf("W;VWCE.DE"), core.savedSheet)
    }

    @Test
    fun removingOneOfTwoSourcesLeavesTheOtherFileAlone() {
        file("a.csv", "h", "a1")
        file("sync-kraken-1.csv", "h", "k1")
        ImportPrefs.modelFiles = listOf("a.csv", "sync-kraken-1.csv")
        CoreService.isRunning = true
        ImportDispatch.rebuildWithout(ImportPrefs.modelFiles, listOf("sync-kraken-1.csv"))
        settle()
        assertEquals(listOf("a1"), core.rows)
        assertEquals(listOf("a.csv"), ImportPrefs.modelFiles)
    }

    @Test
    fun anImportQueuedBeforeAWipeDoesNotRunAfterIt() {
        file("a.csv", "h", "a1")
        CoreService.onCoreThread {
            CoreService.importFile("a.csv", 0)
            WipeEpoch.bumpData()
        }
        settle()
        assertFalse(CoreCodec.INIT_WITH_DATA in core.verbs)
    }

    @Test
    fun deletingOnlyThePriceCachesStopsNoImport() {
        file("a.csv", "h", "a1")
        CoreService.onCoreThread {
            CoreService.importFile("a.csv", 0)
            WipeEpoch.bump()
        }
        settle()
        assertEquals(listOf("a1"), core.rows)
    }

    private companion object {
        const val OWN = "own-export-header"
        const val MARKER = "# balance sheet"
        val CDC = CoreModeMapper.toCoreMode(AppType.CdCsvParser)
    }
}
