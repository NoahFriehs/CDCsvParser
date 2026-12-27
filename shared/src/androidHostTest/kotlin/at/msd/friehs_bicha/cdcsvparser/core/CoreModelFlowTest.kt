package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.CoreCodec.Companion.RS
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppStart
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import at.msd.friehs_bicha.cdcsvparser.util.lastModified
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.SessionFiles
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import at.msd.friehs_bicha.cdcsvparser.util.appendText
import at.msd.friehs_bicha.cdcsvparser.util.readLines
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.exists
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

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
        var onInit: () -> Unit = {}
        private var live = false

        override fun staticPrice(symbol: String) = 0.0

        private fun restore() {
            val stored = File(saveDir(), "state").exists()
            rows = if (saveReadable && stored) savedRows else emptyList()
            sheet = if (stored) savedSheet else emptyList()
        }

        override fun call(verb: String, payload: ByteArray): ByteArray? {
            verbs += verb
            val fields = payload.decodeToString().split(RS)
            return when (verb) {
                CoreCodec.INIT -> {
                    onInit()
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
                    if (!LocalData.keeps) return flag(true).encodeToByteArray()
                    savedRows = rows
                    savedSheet = sheet
                    saveDir().mkdirs()
                    File(saveDir(), "state").writeText("x")
                    flag(true)
                }
                CoreCodec.SHEET_SET -> flag(true).also { sheet = sheet + fields[0] }
                CoreCodec.SHEET_DELETE -> flag(true)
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
        LocalData.set(true)
        SessionFiles.clear()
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

    /** The history lists the newest first: a file picked again is no old entry. */
    @Test
    fun aFilePickedAgainIsTheNewestEntryAndNoSecondOne() {
        fun pick(text: String) = ImportDispatch.storePicked(PickedFile { text.encodeToByteArray() })
        val (first, _) = pick("h\na1\n")
        assertTrue(File(first.toString()).setLastModified(1_000_000))
        val (second, again) = pick("h\nb1\n")
        assertFalse(again)
        assertTrue(File(second.toString()).setLastModified(2_000_000))
        assertEquals(first to true, pick("h\na1\n"))
        assertEquals(listOf(first.name, second.name), ImportDispatch.historyFiles().sortedByDescending { it.lastModified() }.map { it.name })
        ImportDispatch.forgetOriginal()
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

    private fun postsAfter(write: () -> Boolean): Int {
        core.verbs.clear()
        assertTrue(write())
        settle()
        return core.verbs.count { it == CoreCodec.GET_WALLETS }
    }

    /** The posted tiles and chart lines read these entries: a write by any screen has to show there. */
    @Test
    fun anEntryAPostedFigureReadsPostsAgain() {
        file("a.csv", "h", "a1")
        ImportPrefs.modelFiles = listOf("a.csv")
        saved(listOf("a1"))
        start()
        for (kind in listOf("BK", "L", "A", "FL", "OA")) {
            assertEquals(kind, 1, postsAfter { CoreService.sheetUpsert("$kind;u1;x") })
            assertEquals("$kind deleted", 1, postsAfter { CoreService.sheetDeleteEntry(kind + "u1") })
        }
        for (kind in listOf("G", "GP", "W", "AL", "AK", "BG", "CM", "MA", "MP", "FS", "FI", "TO")) {
            assertEquals(kind, 0, postsAfter { CoreService.sheetUpsert("$kind;u1;x") })
            assertEquals("$kind deleted", 0, postsAfter { CoreService.sheetDeleteEntry(kind + "u1") })
        }
    }

    private class SignedIn : CloudAccount {
        override val signedIn = true
        override fun signIn(email: String, password: String, onResult: (CloudAccount.SignIn) -> Unit) = Unit
        override fun signUp(email: String, password: String, onResult: (ok: Boolean, error: String?) -> Unit) = Unit
        override fun sendPasswordReset(email: String, onResult: (ok: Boolean) -> Unit) = Unit
        override fun signOut() = Unit
        override suspend fun delete() = CloudAccount.Deletion.FAILED
        override suspend fun reEncrypt(oldPassword: String, key: CloudKey) = false
    }

    /** Runs [block] signed in; [onSave] = what an upload does before it is acknowledged. */
    private fun withCloud(delayMs: Long, onSave: suspend () -> Unit = {}, block: (saves: () -> Int) -> Unit) {
        var saves = 0
        val delayBefore = service.cloudSaveDelayMs
        cloudAccount = SignedIn()
        cloudSync = object : CloudSync {
            override suspend fun load(service: CoreService, onArrived: () -> Unit) = false
            override suspend fun save(service: CoreService, replace: Boolean): CloudSaveResult {
                saves++
                onSave()
                return CloudSaveResult.WRITTEN
            }
        }
        service.cloudSaveDelayMs = delayMs
        CloudBackup.loaded()
        try {
            block { saves }
        } finally {
            cloudAccount = null
            cloudSync = null
            service.cloudSaveDelayMs = delayBefore
        }
    }

    private fun waitUntil(what: String, met: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!met()) {
            assertTrue(what, System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    @Test
    fun entriesMadeByHandReachTheCloudInOneUpload() = withCloud(delayMs = 150) { saves ->
        assertTrue(CoreService.sheetUpsert("G;g1;x"))
        assertEquals(CloudBackup.State.WAITING, CloudBackup.state)
        assertTrue(CoreService.manualUpsert("T;t1;x"))
        assertTrue(CoreService.sheetDeleteEntry("Gg1"))
        assertEquals(0, saves())
        waitUntil("uploaded") { CloudBackup.state == CloudBackup.State.CURRENT }
        settle()
        assertEquals(1, saves())
    }

    /** The wipe keeps the cloud backup: an upload that waited through it would replace it with the emptied model. */
    @Test
    fun aWipeDropsTheUploadOfAnEarlierEntry() = withCloud(delayMs = 200) { saves ->
        assertTrue(CoreService.sheetUpsert("G;g1;x"))
        // The state still says "waiting": the settings go in a later step of the wipe.
        CoreService.onCoreThread { WipeEpoch.bumpData() }
        Thread.sleep(500)
        settle()
        assertEquals(CloudBackup.State.WAITING, CloudBackup.state)
        assertEquals(0, saves())
    }

    /** The upload carries the model from before the change: it must not be called up to date. */
    @Test
    fun aChangeWhileAnUploadRunsIsStillOwed() {
        val answer = kotlinx.coroutines.CompletableDeferred<Unit>()
        withCloud(delayMs = 60_000, onSave = { answer.await() }) { saves ->
            CoreService.saveToCloud(emptiedByUser = true)
            waitUntil("the upload runs") { saves() == 1 }
            assertTrue(CoreService.sheetUpsert("G;g1;x"))
            answer.complete(Unit)
            settle()
            assertEquals(CloudBackup.State.WAITING, CloudBackup.state)
        }
    }

    @Test
    fun withoutAnAccountAnEntryOwesNoBackup() {
        CloudBackup.loaded()
        assertTrue(CoreService.sheetUpsert("G;g1;x"))
        assertEquals(CloudBackup.State.CURRENT, CloudBackup.state)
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
        ImportDispatch.rebuildWithout(listOf("sync-kraken-1.csv"))
        settle()
        assertEquals(listOf("a1"), core.rows)
        assertEquals(listOf("a.csv"), ImportPrefs.modelFiles)
    }

    @Test
    fun deletingAFileKeepsTheImportThatStillRuns() {
        file("a.csv", "h", "a1")
        file("b.csv", OWN, "b1")
        ImportPrefs.modelFiles = listOf("a.csv")
        CoreService.isRunning = true
        val busy = CountDownLatch(1)
        CoreService.submitToCore { busy.await() }
        CoreService.importFile("b.csv", 0)
        File(tmp.root, "a.csv").delete()
        val deletion = thread { ImportDispatch.rebuildWithout(listOf("a.csv")) }
        Thread.sleep(200)
        busy.countDown()
        deletion.join()
        settle()
        assertEquals(listOf("b1"), core.rows)
        assertEquals(listOf("b.csv"), ImportPrefs.modelFiles)
    }

    @Test
    fun aTypeThatDidNotFitIsAskedAgain() {
        file("x.csv", "h", "BAD")
        ImportDispatch.importStored(Path(AppDirs.filesDir, "x.csv"), dedupNote = false, type = AppType.Kraken)
        settle()
        assertEquals(null, ImportPrefs.fileType("x.csv"))
    }

    @Test
    fun aTypeThatFitIsRemembered() {
        file("x.csv", "h", "x1")
        ImportDispatch.importStored(Path(AppDirs.filesDir, "x.csv"), dedupNote = false, type = AppType.Kraken)
        settle()
        assertEquals(AppType.Kraken, ImportPrefs.fileType("x.csv"))
    }

    @Test
    fun severalPickedFilesAreOneImport() {
        val picks = listOf("a", "b", "c").map {
            file("$it.csv", "h", "${it}1")
            Path(AppDirs.filesDir, "$it.csv") to (it == "a")
        }
        val before = ImportDispatch.runs.value?.seq ?: 0
        ImportDispatch.importStoredAll(picks)
        settle()
        val run = ImportDispatch.runs.value!!
        assertEquals(before + 1, run.seq)
        assertTrue("one of them was a re-upload", run.dedupNote)
        assertEquals("one post for all files", 1, core.verbs.count { it == CoreCodec.GET_WALLETS })
        assertEquals(setOf("a.csv", "b.csv", "c.csv"), ImportPrefs.modelFiles.toSet())
    }

    @Test
    fun anOwnExportPickedAfterAnotherFileKeepsItsRows() {
        file("a.csv", "h", "a1")
        file("own.csv", OWN, "r1")
        ImportDispatch.importStoredAll(listOf("a", "own").map { Path(AppDirs.filesDir, "$it.csv") to false })
        settle()
        assertEquals(listOf("r1", "a1"), core.rows)
        assertEquals(listOf("own.csv", "a.csv"), ImportPrefs.modelFiles)
    }

    @Test
    fun twoOwnExportsPickedTogetherLeaveTheModelAlone() {
        file("a.csv", "h", "a1")
        CoreService.onCoreThread { service.handleImport(null, "a.csv", AppType.CdCsvParser.ordinal) }
        file("own1.csv", OWN, "r1")
        file("own2.csv", OWN, "r2")
        ImportDispatch.importStoredAll(listOf("own1", "own2").map { Path(AppDirs.filesDir, "$it.csv") to false })
        settle()
        assertEquals(listOf("a1"), core.rows)
        val errors = CoreService.errorCounter.value ?: 0
        assertEquals(ImportProblem.TwoOwnExports, CoreService.importProblemAt(errors))
    }

    @Test
    fun oneUnreadableFileOfSeveralLeavesTheOthersIn() {
        file("a.csv", "h", "BAD")
        file("b.csv", "h", "b1")
        file("c.csv", "h", "c1")
        ImportDispatch.importStoredAll(listOf("a", "b", "c").map { Path(AppDirs.filesDir, "$it.csv") to false })
        settle()
        assertEquals(setOf("b1", "c1"), core.rows.toSet())
        assertEquals(setOf("b.csv", "c.csv"), ImportPrefs.modelFiles.toSet())
    }

    @Test
    fun aStartThatFailedBeforeTheScreenOpenedIsStillItsError() {
        AppStart.resetForTest()
        val before = CoreService.errorCounter.value ?: 0
        assertTrue(AppStart.claim())
        // No save and no file: nothing to show.
        start()
        assertEquals(before + 1, CoreService.errorCounter.value)
        ImportDispatch.restoreStarted()
        assertEquals(before, ImportDispatch.runs.value!!.errorsBefore)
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

    /** Queues an import behind the running start and ahead of the rebuild that start asks for. */
    private fun importDuringTheStart(name: String) {
        core.onInit = {
            core.onInit = {}
            thread { CoreService.importFile(name, 0) }.join()
        }
        start()
    }

    @Test
    fun anImportDuringTheStartIsNotRebuiltAway() {
        file("a.csv", "h", "a1")
        file("b.csv", "h", "b1")
        ImportPrefs.modelFiles = listOf("a.csv")
        saved(listOf("a1"))
        importDuringTheStart("b.csv")
        assertEquals(setOf("a1", "b1"), core.savedRows.toSet())
        assertEquals(listOf("a.csv", "b.csv"), ImportPrefs.modelFiles)
    }

    @Test
    fun aThirdFileImportedDuringTheStartStays() {
        file("a.csv", "h", "a1")
        file("b.csv", "h", "b1")
        file("c.csv", "h", "c1")
        ImportPrefs.modelFiles = listOf("a.csv", "b.csv")
        saved(listOf("a1", "b1"))
        importDuringTheStart("c.csv")
        assertEquals(setOf("a1", "b1", "c1"), core.savedRows.toSet())
    }

    /** A sync runs for minutes: what it asks for after the wipe still belongs to the time before it. */
    @Test
    fun aSyncThatBeganBeforeAWipeImportsNothingAfterIt() {
        file("sync-btc-1.csv", "h", "s1")
        val began = JobOrigin.now()
        WipeEpoch.bumpData()
        assertFalse(CoreService.importFileBlocking("sync-btc-1.csv", 0, began))
        assertEquals(emptyList<String>(), core.rows)
        assertTrue(CoreService.importFileBlocking("sync-btc-1.csv", 0))
    }

    private fun Thread.isParked() = state == Thread.State.WAITING || state == Thread.State.TIMED_WAITING

    /** The rebuild a running start queues at its end must not bring the deleted data back. */
    @Test
    fun aWipeDuringTheFirstStepOfAStartIsTheLastWord() {
        file("a.csv", "h", "a1")
        file("b.csv", "h", "b1")
        ImportPrefs.modelFiles = listOf("a.csv", "b.csv")
        saved(listOf("a1", "b1"))
        val epoch = WipeEpoch.current()
        var wipe: Thread? = null
        core.onInit = {
            core.onInit = {}
            wipe = thread { runBlocking { CoreService.deleteAllData() } }
            // The epoch moves before the core step is queued: only a parked wipe
            // thread is behind this start and ahead of what it queues.
            while (WipeEpoch.current() == epoch || !wipe!!.isParked()) Thread.sleep(5)
        }
        service.dispatchFastStart()
        settle()
        wipe!!.join(20_000)
        settle()
        assertFalse(CoreCodec.INIT_WITH_DATA in core.verbs)
        assertEquals(emptyList<String>(), core.rows)
        assertFalse(File(tmp.root, "save/state").exists())
    }

    @Test
    fun anOpenAppWhoseSavedRowsAreDamagedRebuildsThemToo() {
        file("a.csv", "h", "a1")
        ImportPrefs.modelFiles = listOf("a.csv")
        saved(listOf("a1"), sheet = listOf("L;loan"), readable = false)
        service.dispatchSavedModel()
        settle()
        assertEquals(listOf("a1"), core.rows)
        assertEquals(listOf("L;loan"), core.sheet)
    }

    @Test
    fun aStartThatCanShowNothingSaysSo() {
        file("a.csv", "h", "BAD")
        ImportPrefs.modelFiles = listOf("a.csv")
        saved(listOf("a1"), readable = false)
        val errors = CoreService.errorCounter.value ?: 0
        start()
        assertEquals(errors + 1, CoreService.errorCounter.value ?: 0)
    }

    /** Nothing is stored in this mode: the session's rows are the only copy. */
    @Test
    fun aFailedSecondReadKeepsTheRowsOfASessionThatStoresNothing() {
        LocalData.set(false)
        fun session(name: String, text: String) = Path(AppDirs.filesDir, name).writeText(text)
        session("a.csv", "h\na1\n")
        session("b.csv", "h\nb1\n")
        CoreService.onCoreThread { service.parseCombinedSelection(listOf("a.csv", "b.csv"), 0) }
        CoreService.sheetUpsert("L;loan")
        assertEquals(listOf("a1", "b1"), core.rows)
        session("b.csv", "h\nBAD\n")
        CoreService.onCoreThread { service.parseCombinedSelection(listOf("a.csv", "b.csv"), 0, savedModel = true) }
        settle()
        assertTrue("a1" in core.rows)
        assertEquals(listOf("L;loan"), core.sheet)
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

    /** The names of the files on the disk that hold [text]. */
    private fun onDisk(text: String) =
        tmp.root.walk().filter { it.isFile && text in it.readText() }.map { it.name }.toList()

    @Test
    fun keepingNothingEmptiesTheDiskAndTheSessionGoesOn() = runBlocking {
        file("a.csv", "h", "row-a")
        saved(listOf("row-a"))
        CoreService.onCoreThread { service.handleFileImport("a.csv", 0) }
        assertTrue(CoreService.setKeepNothing(true))
        assertEquals(emptyList<String>(), onDisk("row-a"))
        assertFalse(File(tmp.root, "save/state").exists())

        // A second file joins the model: the first one is read again, from memory.
        val picked = Path(AppDirs.filesDir, "b.csv")
        picked.writeText("h\nrow-b\n")
        CoreService.onCoreThread { service.handleFileImport("b.csv", 0) }
        assertEquals(setOf("row-a", "row-b"), core.rows.toSet())
        assertEquals(setOf("a.csv", "b.csv"), ImportDispatch.historyFiles().map { it.name }.toSet())
        assertEquals(emptyList<String>(), onDisk("row-"))
        assertFalse(File(tmp.root, "save/state").exists())
    }

    /** Switches the mode on while nothing in [dir] can be deleted; what the switch answered. */
    private suspend fun keepNothingWithLocked(dir: File): Boolean {
        assertTrue(dir.setWritable(false))
        return try {
            CoreService.setKeepNothing(true)
        } finally {
            dir.setWritable(true)
        }
    }

    @Test
    fun aSaveThatCannotBeDeletedIsReportedAndGoesAtTheNextStart() = runBlocking {
        saved(listOf("row-a"))
        val save = File(tmp.root, "save")
        File(save, "state").writeText("x")
        assertFalse(keepNothingWithLocked(save))
        assertTrue(File(save, "state").exists())
        // The mode is on all the same, so the next start tries again.
        assertTrue(StartupPrefs.keepNothing)
        CoreService.clearStoredData()
        assertFalse(File(save, "state").exists())
    }

    @Test
    fun anImportFileThatCannotBeDeletedIsReported() = runBlocking {
        file("a.csv", "h", "row-a")
        assertFalse(keepNothingWithLocked(tmp.root))
        assertEquals(listOf("a.csv"), onDisk("row-a"))
        CoreService.clearStoredData()
        assertEquals(emptyList<String>(), onDisk("row-a"))
    }

    @Test
    fun aWipeThatDeletedEverythingNamesNoStep() = runBlocking {
        file("a.csv", "h", "row-a")
        saveFile()
        assertEquals(emptySet<DataWipe.Step>(), CoreService.deleteAllData().failed)
        assertEquals(emptyList<String>(), onDisk("row-a"))
        assertFalse(File(tmp.root, "save/state").exists())
    }

    @Test
    fun aWipeNamesTheSaveItCouldNotDeleteAndDoesTheRest() = runBlocking {
        file("a.csv", "h", "row-a")
        val save = saveFile().parentFile!!
        assertTrue(save.setWritable(false))
        try {
            assertEquals(setOf(DataWipe.Step.CORE_SAVE_FILES), CoreService.deleteAllData().failed)
        } finally {
            save.setWritable(true)
        }
        assertEquals(emptyList<String>(), onDisk("row-a"))
    }

    @Test
    fun aWipeNamesAStepThatThrewAndALogItCouldNotEmpty() = runBlocking {
        // A directory in the log's place cannot be written.
        assertTrue(File(CoreService.logFilePath).mkdirs())
        wipeHooks = object : WipeHooks {
            override suspend fun deleteLegacyDatabase() = error("locked")
            override suspend fun clearPreferences() = true
            override suspend fun deleteSyncFiles() = true
            override suspend fun clearWidgets() = true
        }
        try {
            assertEquals(setOf(DataWipe.Step.LEGACY_DB, DataWipe.Step.LOGS), CoreService.deleteAllData().failed)
        } finally {
            wipeHooks = null
        }
    }

    @Test
    fun aWipeNamesTheSettingsItCouldNotClear() = runBlocking {
        wipeHooks = object : WipeHooks {
            override suspend fun deleteLegacyDatabase() = Unit
            override suspend fun clearPreferences() = false
            override suspend fun deleteSyncFiles() = true
            override suspend fun clearWidgets() = true
        }
        try {
            assertEquals(setOf(DataWipe.Step.DATASTORE), CoreService.deleteAllData().failed)
        } finally {
            wipeHooks = null
        }
    }

    /** A save on the disk, where the core would have written it. */
    private fun saveFile() = File(CoreService.savePath, "state").apply {
        parentFile!!.mkdirs()
        writeText("x")
    }

    @Test
    fun keepingDataAgainStoresWhatTheSessionHolds() = runBlocking {
        CoreService.setKeepNothing(true)
        Path(AppDirs.filesDir, "a.csv").writeText("h\nrow-a\n")
        CoreService.onCoreThread { service.handleFileImport("a.csv", 0) }
        assertEquals(emptyList<String>(), onDisk("row-a"))
        assertTrue(CoreService.setKeepNothing(false))
        assertEquals(listOf("a.csv"), onDisk("row-a"))
        assertEquals(listOf("row-a"), core.savedRows)
        assertTrue(File(tmp.root, "save/state").exists())
    }

    @Test
    fun aDeletedSessionFileIsGone() {
        LocalData.set(false)
        val path = Path(AppDirs.filesDir, "a.csv")
        path.writeText("h\n1\n")
        path.appendText("2\n")
        assertEquals(listOf("h", "1", "2"), path.readLines())
        assertTrue(path.delete())
        assertFalse(path.exists())
        assertEquals(emptyList<Path>(), ImportDispatch.historyFiles())
    }

    private companion object {
        const val OWN = "own-export-header"
        const val MARKER = "# balance sheet"
        val CDC = CoreModeMapper.toCoreMode(AppType.CdCsvParser)
    }
}
