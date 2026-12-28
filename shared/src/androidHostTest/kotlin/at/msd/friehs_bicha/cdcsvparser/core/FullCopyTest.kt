package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.core.CoreCodec.Companion.RS
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_saved
import at.msd.friehs_bicha.cdcsvparser.ui.nav.FullCopyViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SaveTarget
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.SessionFiles
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.passwordCipher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.files.Path
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The full copy's file, and the exchange of what is on the device over a core that keeps its rows in the save files. */
@OptIn(ExperimentalCoroutinesApi::class)
class FullCopyTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Rows and entries live in the `state` file; a save whose text is "BROKEN" loads as nothing. */
    private class FileCore(private val dir: () -> File) : CoreNative {
        var rows = emptyList<String>()
        var sheet = emptyList<String>()
        var onLoad: () -> Unit = {}
        var onClear: () -> Unit = {}
        var refusesSave = false
        val queries = ArrayList<String>()
        override fun staticPrice(symbol: String) = 0.0

        private fun read(): Boolean {
            val state = File(dir(), "state")
            rows = emptyList()
            if (!state.exists() || !File(dir(), "wallets").exists() || state.readText() == "BROKEN") return false
            val (r, s) = state.readText().split('#')
            rows = r.split(',').filter { it.isNotEmpty() }
            sheet = s.split(',').filter { it.isNotEmpty() }
            return true
        }

        private fun save() {
            dir().mkdirs()
            File(dir(), "state").writeText(rows.joinToString(",") + "#" + sheet.joinToString(","))
            File(dir(), "wallets").writeText("w")
            File(dir(), "cardWallets").writeText("c")
        }

        override fun call(verb: String, payload: ByteArray): ByteArray {
            val fields = payload.decodeToString().split(RS)
            return when (verb) {
                CoreCodec.INIT -> if (fields[1].isEmpty() || read()) "1" else "0"
                CoreCodec.LOAD -> "OK".also { read(); onLoad() }
                CoreCodec.SAVE -> if (refusesSave) "0" else "1".also { save() }
                CoreCodec.QUERY -> "0".also { queries += fields[0] }
                CoreCodec.SHEET_CLEAR -> "OK".also { sheet = emptyList(); onClear() }
                CoreCodec.CLEAR_ALL -> "OK".also { rows = emptyList() }
                CoreCodec.GET_MODES -> if (rows.isEmpty()) "0" else "1"
                CoreCodec.INIT_WITH_DATA -> "1".also { rows = listOf("read from the file again") }
                CoreCodec.DETECT_MODE -> "0"
                CoreCodec.GET_WALLETS -> "NULL"
                else -> "0"
            }.encodeToByteArray()
        }
    }

    private lateinit var core: FileCore
    private lateinit var before: CoreCodec
    private val cipher = passwordCipher!!
    private fun f(name: String) = File(tmp.root, name)

    @Before
    fun setUp() {
        PreferenceStore.resetForTest()
        PreferenceStore.applyLoaded(emptyMap())
        AppDirs.init(Path(tmp.root.path))
        core = FileCore { f("save") }
        before = CoreService.codec
        CoreService.codec = CoreCodec(core)
        CoreService.isCoreInitialized = true
        CoreService.isRunning = true
        core.rows = listOf("old1", "old2")
        core.sheet = listOf("loan")
        CoreService.instance.save(CoreService.savePath)
        f("old.csv").writeText("old file")
        f("history_prices.json").writeText("old prices")
        ImportPrefs.modelFiles = listOf("old.csv")
    }

    @After
    fun tearDown() {
        repeat(4) { CoreService.onCoreThread { } }
        LocalData.set(true)
        SessionFiles.clear()
        CoreService.codec = before
        CoreService.isCoreInitialized = false
        CoreService.isRunning = false
        PreferenceStore.resetForTest()
    }

    private fun entry(name: String, text: String) = FullCopyFile.Entry(name, 1_700_000_000_000, text.toByteArray())

    private fun copy(state: String = "new1#goal", modes: Int = 1, vararg more: FullCopyFile.Entry) = FullCopyFile.Content(
        modes,
        JsonObject(mapOf(PreferenceHelper.MODEL_FILES to JsonPrimitive("new.csv"), PreferenceHelper.DELTA_BASIS_30D to JsonPrimitive(true),
            PreferenceHelper.SECURE_SCREENS to JsonPrimitive(false))),
        listOf(entry("save/state", state), entry("save/wallets", "w"), entry("save/cardWallets", "c"), entry("new.csv", "new file"),
            entry("history_prices.json", "new prices")) + more,
    )

    private fun assertOld() {
        assertEquals("old1,old2#loan", f("save/state").readText())
        assertEquals("old file", f("old.csv").readText())
        assertEquals("old prices", f("history_prices.json").readText())
        assertFalse(f("new.csv").exists())
        assertNothingLeft()
    }

    private fun assertNothingLeft() = assertEquals(emptyList<String>(), tmp.root.list()!!.filter { it.startsWith("copy_") })

    @Test
    fun goingBackLosesNothingWhenThePresentStateCannotBeStored() = runBlocking {
        assertTrue(CoreService.onCoreThread { SaveHistory.keepNow(1) })
        val state = SaveHistory.states().single()
        core.rows = listOf("todays work")
        core.refusesSave = true
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.goBackTo(state))
        assertEquals(listOf("todays work"), core.rows)
        assertEquals(listOf(state), SaveHistory.states())
        // An emptied model is no failed save: that way back stays open.
        core.refusesSave = false
        core.rows = emptyList()
        core.sheet = emptyList()
        assertEquals(FullCopy.Opened.DONE, FullCopy.goBackTo(state))
        assertEquals(listOf("old1", "old2"), core.rows)
    }

    @Test
    fun entriesAreTakenOnlyOverAStateThatIsKept() = runBlocking {
        val entries = listOf(EntryMerge.Entry("G;g1;Bike;1000;-;ASSETS", 5))
        fun puts() = core.queries.count { it.startsWith("SHEETPUT") }
        core.refusesSave = true
        assertNull(FullCopy.takeEntries(entries))
        assertEquals("the save was refused", 0, puts())
        core.refusesSave = false
        // A file where the folder of the states should be: the save works, keeping it does not.
        f("save_history").writeText("in the way")
        assertNull(FullCopy.takeEntries(entries))
        assertEquals("the state was not kept", 0, puts())
        assertTrue(f("save_history").delete())
        FullCopy.takeEntries(entries)
        assertEquals(1, puts())
        assertEquals(1, SaveHistory.states().size)
    }

    // ---- the file -----------------------------------------------------------

    private fun write(password: String = "correct horse") = FullCopyFile.write(copy(), password, 1234L, cipher, iterations = 1000)
    private fun header(bytes: ByteArray) = (FullCopyFile.look(bytes) as FullCopyFile.Look.Ok).header

    @Test
    fun whatGoesInComesOut() {
        val header = header(write())
        assertEquals(1234L, header.createdMs)
        val read = FullCopyFile.open(header, "correct horse", cipher)!!
        assertEquals(1, read.modes)
        assertEquals(copy().settings, read.settings)
        assertEquals(copy().files.map { it.name to it.modifiedMs }, read.files.map { it.name to it.modifiedMs })
        read.files.zip(copy().files).forEach { (a, b) -> assertArrayEquals(b.bytes, a.bytes) }
    }

    @Test
    fun anotherPasswordOrAChangedByteOpensNothing() {
        val bytes = write()
        assertNull(FullCopyFile.open(header(bytes), "wrong horse", cipher))
        // Each part counts: the encrypted end, and the readable header.
        assertNull(FullCopyFile.open(header(bytes.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }), "correct horse", cipher))
        val text = bytes.toString(Charsets.ISO_8859_1).replace("1234", "9234").toByteArray(Charsets.ISO_8859_1)
        assertNull(FullCopyFile.open(header(text), "correct horse", cipher))
        assertNull(FullCopyFile.open(header(bytes.copyOf(bytes.size - 20)), "correct horse", cipher))
    }

    @Test
    fun aCutOrForeignFileIsNoCopyAndANewerOneIsNamed() {
        val bytes = write()
        listOf(0, 5, 9, 12, 40).forEach { assertEquals("$it bytes", FullCopyFile.Look.NoCopy, FullCopyFile.look(bytes.copyOf(it))) }
        assertEquals(FullCopyFile.Look.NoCopy, FullCopyFile.look("Date;Amount\n1;2\n".toByteArray()))
        fun with(from: String, to: String) =
            FullCopyFile.look(bytes.toString(Charsets.ISO_8859_1).replace(from, to).toByteArray(Charsets.ISO_8859_1))
        assertEquals(FullCopyFile.Look.TooNew, with("\"format\":1", "\"format\":2"))
        val newer = JsonObject(mapOf("format" to JsonPrimitive(1), "save" to JsonPrimitive(FullCopyFile.SAVE_VERSION + 1))).toString().toByteArray()
        val file = "CDCSVCOPY".toByteArray() + byteArrayOf(0, 0, 0, newer.size.toByte()) + newer
        assertEquals(FullCopyFile.Look.TooNew, FullCopyFile.look(file))
    }

    @Test
    fun theSaveVersionIsTheCores() {
        val header = File("../app/src/main/cpp/BinaryIO.h").readText()
        val current = Regex("""kVersionCurrent = (\w+);""").find(header)!!.groupValues[1]
        assertEquals(FullCopyFile.SAVE_VERSION, Regex("$current = (\\d+)").find(header)!!.groupValues[1].toInt())
    }

    @Test
    fun everySettingIsSorted() {
        val keys = Regex("""const val (\w+) = "([^"]+)"""")
            .findAll(File("src/commonMain/kotlin/at/msd/friehs_bicha/cdcsvparser/util/PreferenceHelper.kt").readText())
            .associate { it.groupValues[1] to it.groupValues[2] } - "PREFS_NAME"
        assertEquals(keys.values.toSet(), FullCopy.COPIED_SETTINGS + FullCopy.KEPT_SETTINGS - ServicePrefs.llmTextKeys)
        assertEquals(emptySet<String>(), FullCopy.COPIED_SETTINGS intersect FullCopy.KEPT_SETTINGS)
        // A copy never holds a secret or loosens what protects the device that opens it.
        listOf("key", "password", "privacy", "secure", "keep_no").forEach { word ->
            assertEquals(emptyList<String>(), FullCopy.COPIED_SETTINGS.filter { word in it })
        }
    }

    // ---- the exchange -------------------------------------------------------

    @Test
    fun aCopyHoldsTheModelItsFilesAndTheSettings() = runBlocking {
        UiPrefs.deltaBasis30d = true
        UiPrefs.privacyMode = true
        f("month_ledger.txt").writeText("not ours")
        val bytes = FullCopy.create("correct horse", cipher)!!
        val read = FullCopyFile.open(header(bytes), "correct horse", cipher)!!
        assertEquals(setOf("save/state", "save/wallets", "save/cardWallets", "old.csv", "history_prices.json"), read.files.map { it.name }.toSet())
        assertEquals(setOf(PreferenceHelper.MODEL_FILES, PreferenceHelper.DELTA_BASIS_30D), read.settings.keys)
    }

    @Test
    fun openingReplacesEverything() = runBlocking {
        UiPrefs.allocationExpanded = true
        assertEquals(FullCopy.Opened.DONE, FullCopy.open(copy()))
        repeat(4) { CoreService.onCoreThread { } }
        // Exactly what the copy holds: read again, the files could give other rows than the save has.
        assertEquals(listOf("new1"), core.rows)
        assertEquals(listOf("goal"), core.sheet)
        assertEquals("new1#goal", f("save/state").readText())
        assertEquals("new file", f("new.csv").readText())
        assertEquals(1_700_000_000_000, f("new.csv").lastModified())
        assertEquals("new prices", f("history_prices.json").readText())
        assertFalse(f("old.csv").exists())
        assertEquals(listOf("new.csv"), ImportPrefs.modelFiles)
        assertTrue(UiPrefs.deltaBasis30d)
        // Never set where the copy was made; and what protects this device is not the copy's to change.
        assertFalse(UiPrefs.allocationExpanded)
        assertTrue(UiPrefs.secureScreens)
        assertNothingLeft()
    }

    @Test
    fun syncsAreClosedDuringTheExchangeAndOpenedAfterIt() = runBlocking {
        val calls = mutableListOf<String>()
        wipeHooks = object : WipeHooks {
            override suspend fun deleteLegacyDatabase() = Unit
            override suspend fun clearPreferences() = true
            override suspend fun deleteSyncFiles() = true
            override suspend fun clearWidgets() = true
            override fun closeSync() { calls += "closed, old file there: ${f("old.csv").exists()}" }
            override fun reopenSync(startOver: Boolean) { calls += "open, start over: $startOver" }
            // A process that ends after "done" never comes back to it.
            override fun resetSyncCursors() { calls += "cursors reset at ${f("copy_old/STATE").readText()}" }
        }
        try {
            FullCopy.open(copy(state = "BROKEN"))
            FullCopy.open(copy())
        } finally {
            wipeHooks = null
        }
        val closed = "closed, old file there: true"
        assertEquals(listOf(closed, "open, start over: false", closed, "cursors reset at swap", "open, start over: true"), calls)
    }

    /** A place that stores what [kept] makes of the bytes. */
    private fun place(kept: (ByteArray) -> ByteArray = { it }) = object : SaveTarget {
        var bytes = ByteArray(0)
        override fun write(bytes: ByteArray) { this.bytes = kept(bytes) }
        override fun read() = bytes
    }

    @Test
    fun aChosenPlaceAlwaysGetsAnAnswer() = runBlocking {
        assertNull("cancelled", FullCopyViewModel().writeCopy(null))
        // The process ended behind the system's save page: the place is there, the copy is not.
        assertEquals(Res.string.full_copy_save_failed, FullCopyViewModel().writeCopy(place()))
    }

    @Test
    fun aCopyThatWasNotStoredWholeIsNotCalledSaved() = runBlocking {
        suspend fun saveTo(target: SaveTarget) = FullCopyViewModel().let { vm ->
            assertNull(vm.makeCopy("correct horse"))
            vm.writeCopy(target)
        }
        assertEquals(Res.string.full_copy_saved, saveTo(place()))
        assertEquals(Res.string.full_copy_save_failed, saveTo(place { it.copyOf(it.size / 2) }))
        val unreadable = object : SaveTarget {
            override fun write(bytes: ByteArray) = Unit
            override fun read(): ByteArray = throw java.io.IOException("write only")
        }
        assertEquals(Res.string.full_copy_save_failed, saveTo(unreadable))
    }

    /** A new font size recreates the activity while the core exchanges the files. */
    @Test
    fun anOpeningOutlivesTheScreenThatAskedForIt() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val vm = FullCopyViewModel()
            val screen = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { vm.openCopy(header(write()), "correct horse") }
            core.onLoad = { screen.cancel() }
            screen.join()
            withTimeoutOrNull(10_000) { while (vm.copyStep != null) delay(10) }
            assertNull("still waiting", vm.copyStep)
            assertEquals(listOf("goal"), core.sheet)
            assertEquals(Res.string.full_copy_opened, vm.outcome)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theCopiedCurrencyShowsAtOnce() = runBlocking {
        val c = copy()
        val settings = JsonObject(c.settings + (PreferenceHelper.DISPLAY_CURRENCY to JsonPrimitive("USD")))
        val rate = entry("stock_prices.json", """{"fx":{"USD":{"currentEur":0.9,"fetchedAtSec":1700000000,"daily":{"19675":0.9}}}}""")
        try {
            assertEquals(FullCopy.Opened.DONE, FullCopy.open(FullCopyFile.Content(c.modes, settings, c.files + rate)))
            assertEquals("USD", DisplayCurrency.code)
        } finally {
            DisplayCurrency.apply("EUR", null, emptyList())
        }
    }

    @Test
    fun aCopyNamesTheAssistantsServerButNotItsKey() = runBlocking {
        ServicePrefs.llmProvider = LlmSummary.Provider.LOCAL
        ServicePrefs.llmBaseUrl = "http://10.0.0.2:8080"
        ServicePrefs.llmModel = "qwen"
        val read = FullCopyFile.open(header(FullCopy.create("correct horse", cipher)!!), "correct horse", cipher)!!
        assertEquals(setOf("LOCAL", "http://10.0.0.2:8080", "qwen"),
            read.settings.filterKeys { it.startsWith("llm_") }.values.map { (it as JsonPrimitive).content }.toSet())
    }

    @Test
    fun theHintNamesThePageByItsTitle() {
        for (values in listOf("values", "values-de")) {
            val text = File("src/commonMain/composeResources/$values/strings.xml").readText()
            fun of(name: String) = Regex("<string name=\"$name\">(.*?)</string>").find(text)!!.groupValues[1]
            assertTrue(values, of("settings_page_data") in of("full_copy_use_settings"))
        }
    }

    @Test
    fun nothingOfTheModelBeforeFollowsTheCopy() = runBlocking {
        // Swiped away with the undo note still up: its timer must not take the copy's file of that name.
        ImportDispatch.pendingDeletes.add("new.csv")
        CoreService.lastFailedLines = 3
        assertEquals(FullCopy.Opened.DONE, FullCopy.open(copy()))
        assertFalse(ImportDispatch.pendingDeletes.due("new.csv"))
        assertEquals(0, CoreService.lastFailedLines)
    }

    @Test
    fun aRollbackThatFailsIsAnAnswerNotACrash() = runBlocking {
        // The old files cannot return: a folder stands where one of them belongs, and it is not empty.
        core.onLoad = { File(tmp.root, "old.csv/x").mkdirs() }
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(copy(state = "BROKEN")))
        core.onLoad = {}
        // What is needed to try again at the next start is still there.
        File(tmp.root, "old.csv").deleteRecursively()
        FullCopy.finishInterrupted()
        assertOld()
    }

    @Test
    fun aSecondTryKeepsTheFilesAFailedWayBackLeftWaiting() = runBlocking {
        core.onLoad = { File(tmp.root, "old.csv/x").mkdirs() }
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(copy(state = "BROKEN")))
        core.onLoad = {}
        File(tmp.root, "old.csv").deleteRecursively()
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(copy(state = "BROKEN")))
        repeat(4) { CoreService.onCoreThread { } }
        assertEquals(listOf("old1", "old2"), core.rows)
        assertEquals(listOf("loan"), core.sheet)
        assertOld()
    }

    @Test
    fun whileTheOldFilesCannotReturnNoCopyIsOpened() = runBlocking {
        core.onLoad = { File(tmp.root, "old.csv/x").mkdirs() }
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(copy(state = "BROKEN")))
        core.onLoad = {}
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(copy()))
        File(tmp.root, "old.csv").deleteRecursively()
        FullCopy.finishInterrupted()
        assertOld()
    }

    @Test
    fun aCopyWhoseEndCannotBeStoredChangesNothing() = runBlocking {
        // Loaded, then the storage is full: "done" cannot be written.
        core.onLoad = { f("copy_old").setWritable(false) }
        core.onClear = { f("copy_old").setWritable(true) }
        try {
            assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(copy()))
        } finally {
            f("copy_old").setWritable(true)
            core.onLoad = {}
        }
        repeat(4) { CoreService.onCoreThread { } }
        assertEquals(listOf("old1", "old2"), core.rows)
        assertOld()
    }

    @Test
    fun anExchangeThatCannotBeginKeepsTheEntries() = runBlocking {
        // The new files are written, then nothing more can be created: the old ones never left their places.
        val settings = copy().settings
        val lastWritten = object : Map<String, JsonElement> by settings {
            override val entries get() = settings.entries.also { tmp.root.setWritable(false) }
        }
        core.onLoad = { tmp.root.setWritable(true) }
        try {
            val content = copy().let { FullCopyFile.Content(it.modes, JsonObject(lastWritten), it.files) }
            assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(content))
        } finally {
            tmp.root.setWritable(true)
            core.onLoad = {}
        }
        repeat(4) { CoreService.onCoreThread { } }
        assertEquals(listOf("loan"), core.sheet)
        // The next save writes what the core holds.
        CoreService.instance.save(CoreService.savePath)
        FullCopy.finishInterrupted()
        assertOld()
    }

    @Test
    fun aCopyTheCoreCannotLoadChangesNothing() = runBlocking {
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(copy(state = "BROKEN")))
        repeat(4) { CoreService.onCoreThread { } }
        assertEquals(listOf("old1", "old2"), core.rows)
        assertEquals(listOf("loan"), core.sheet)
        assertEquals(listOf("old.csv"), ImportPrefs.modelFiles)
        assertOld()
    }

    @Test
    fun aCopyWithoutItsSaveIsRefused() = runBlocking {
        val cut = copy().let { c -> FullCopyFile.Content(c.modes, c.settings, c.files.filterNot { it.name == "save/wallets" }) }
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(cut))
        assertOld()
    }

    @Test
    fun aNameInTheFileNeverChoosesWhereItLands() = runBlocking {
        val names = listOf("../escape.csv", "save/../../escape.csv", "datastore/settings.preferences_pb", "app_secrets.bin", "save/other", ".hidden.csv", "a/b.csv")
        assertEquals(FullCopy.Opened.DONE, FullCopy.open(copy(more = names.map { entry(it, "x") }.toTypedArray())))
        assertFalse(File(tmp.root.parentFile, "escape.csv").exists())
        assertEquals(setOf("history_prices.json", "new.csv", "save"), tmp.root.list()!!.toSet() - setOf("log"))
        assertEquals(setOf("cardWallets", "state", "wallets"), f("save").list()!!.toSet())
    }

    @Test
    fun whileNoDataIsKeptNothingIsCopiedOrOpened() = runBlocking {
        LocalData.set(false)
        assertNull(FullCopy.create("correct horse", cipher))
        assertEquals(FullCopy.Opened.NOTHING_CHANGED, FullCopy.open(copy()))
        LocalData.set(true)
        assertOld()
        assertNotNull(FullCopy.create("correct horse", cipher))
    }

    // ---- a process that ends in between -------------------------------------

    /** The folders as an exchange leaves them after [aside] files were put aside and, with [state] swap, [placed] new ones are in place. */
    private fun interrupted(state: String, aside: Int, placed: Int) {
        val old = listOf("save/wallets", "save/cardWallets", "save/state", "old.csv", "history_prices.json")
        f("copy_old/save").mkdirs()
        f("copy_new/save").mkdirs()
        f("copy_old/STATE").writeText(state)
        copy().files.forEach { f("copy_new/${it.name}").writeBytes(it.bytes) }
        f("copy_new/SETTINGS").writeText(copy().settings.toString())
        old.take(aside).forEach { check(f(it).renameTo(f("copy_old/$it"))) }
        copy().files.take(placed).forEach { check(f("copy_new/${it.name}").renameTo(f(it.name))) }
    }

    @Test
    fun anEndBeforeTheLoadBringsTheOldFilesBack() {
        val all = 5
        for (aside in 0..all) {
            interrupted("aside", aside, placed = 0)
            FullCopy.finishInterrupted()
            assertOld()
        }
        for (placed in 0..all) {
            interrupted("swap", all, placed)
            FullCopy.finishInterrupted()
            assertOld()
        }
        assertEquals(listOf("old.csv"), ImportPrefs.modelFiles)
    }

    @Test
    fun anEndAfterTheLoadFinishesTheSettings() {
        interrupted("done", aside = 5, placed = 5)
        FullCopy.finishInterrupted()
        assertEquals("new1#goal", f("save/state").readText())
        assertEquals(listOf("new.csv"), ImportPrefs.modelFiles)
        assertTrue(UiPrefs.deltaBasis30d)
        assertNothingLeft()
    }

    @Test
    fun aBackgroundPassReadsTheSaveAfterTheRepair() {
        StartupPrefs.isDataLocal = true
        interrupted("swap", aside = 5, placed = 5)
        core.rows = emptyList()
        core.sheet = emptyList()
        CoreService.isRunning = false
        CoreService.symbolsForBackgroundPass()
        assertEquals(listOf("old1", "old2"), core.rows)
        assertEquals(listOf("loan"), core.sheet)
        assertOld()
    }

    /** With coin prices in the cache the pass never asks for the symbols: its first question loads the save. */
    @Test
    fun anyFirstQuestionReadsTheSaveAfterTheRepair() {
        for (ask in listOf<() -> Unit>({ CoreService.query("OPEN") }, { CoreService.sheetLines("L") }, { CoreService.instance.init("", CoreService.savePath) })) {
            interrupted("swap", aside = 5, placed = 5)
            core.rows = emptyList()
            core.sheet = emptyList()
            CoreService.isRunning = false
            CoreService.onCoreThread(ask)
            assertEquals(listOf("old1", "old2"), core.rows)
            assertEquals(listOf("loan"), core.sheet)
            assertOld()
        }
    }

    /** Killed before the new save was in place: there is no save to see, and the repair must still come first. */
    @Test
    fun aSaveThatIsStillAsideIsPutBackBeforeAnEmptyCoreStarts() {
        interrupted("swap", aside = 5, placed = 0)
        core.rows = emptyList()
        core.sheet = emptyList()
        CoreService.isRunning = false
        CoreService.query("OPEN")
        assertEquals(listOf("old1", "old2"), core.rows)
        assertOld()
    }

    /** What cannot return: a folder stands where the old file belongs, and it is not empty. */
    private fun blockedRepair() {
        interrupted("swap", aside = 5, placed = 5)
        File(tmp.root, "old.csv/x").mkdirs()
        core.rows = emptyList()
        core.sheet = emptyList()
        CoreService.isRunning = false
    }

    @Test
    fun aSaveThatIsNotWholeIsNeitherLoadedNorWritten() {
        blockedRepair()
        assertFalse(CoreService.onCoreThread { CoreService.instance.init("", CoreService.savePath) })
        CoreService.query("OPEN")
        assertEquals(emptyList<String>(), core.rows)
        assertFalse(CoreService.isRunning)
        assertFalse(CoreService.instance.save(CoreService.savePath))
        val errors = CoreService.errorCounter.value ?: 0
        assertFalse(CoreService.onCoreThread { CoreService.instance.handleFileImport("new.csv", 0) })
        assertEquals(ImportProblem.CopyUnfinished, CoreService.importProblemAt(errors + 1))
        // The other program let go: everything is back.
        File(tmp.root, "old.csv").deleteRecursively()
        CoreService.query("OPEN")
        assertEquals(listOf("old1", "old2"), core.rows)
        assertOld()
    }

    @Test
    fun aWipeTakesWhatAFailedOpeningKept() = runBlocking {
        for (wipe in listOf<suspend () -> Unit>({ CoreService.deleteAllData() }, { CoreService.clearStoredData() })) {
            interrupted("aside", aside = 5, placed = 0)
            wipe()
            assertNothingLeft()
            FullCopy.finishInterrupted()
            assertFalse(f("old.csv").exists() || f("save/state").exists())
            setUp()
        }
    }

    @Test
    fun aRebuildWithoutOneOfItsFilesKeepsTheSave() {
        ImportPrefs.modelFiles = listOf("old.csv", "gone.csv")
        val errors = CoreService.errorCounter.value ?: 0
        CoreService.instance.rebuildModel(savedModel = true, atStart = true)
        repeat(4) { CoreService.onCoreThread { } }
        assertEquals("old1,old2#loan", f("save/state").readText())
        assertEquals(ImportProblem.NotReadAgain("gone.csv"), CoreService.importProblemAt(errors + 1))
        assertEquals(listOf("old.csv", "gone.csv"), ImportPrefs.modelFiles)
    }

    @Test
    fun entriesMadeAfterTheCopyAreNamedBeforeItReplacesThem() = runBlocking {
        val header = header(write())
        fun asked() = FullCopyViewModel.CopyStep.AskOpen(header).editedSinceMs
        assertNull(asked())
        StartupPrefs.lastEditMs = header.createdMs + 1
        assertEquals(header.createdMs + 1, asked())
        StartupPrefs.lastEditMs = 0
        CoreService.onCoreThread { CoreService.instance.backUpSoon() }
        assertTrue(asked()!! > header.createdMs)
    }

    @Test
    fun halfWrittenNewFilesAreThrownAway() {
        f("copy_new/save").mkdirs()
        f("copy_new/save/state").writeText("half")
        FullCopy.finishInterrupted()
        assertOld()
    }
}
