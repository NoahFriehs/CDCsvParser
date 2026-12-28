package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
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

/** When a save is kept as an earlier state, and which ones stay. */
class SaveHistoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val day = 24 * 60 * 60 * 1000L
    private val start = 1_800_000_000_000L

    @Before
    fun setUp() {
        PreferenceStore.resetForTest()
        PreferenceStore.applyLoaded(emptyMap())
        AppDirs.init(Path(tmp.root.path))
    }

    @After
    fun tearDown() {
        LocalData.set(true)
        PreferenceStore.resetForTest()
    }

    private fun save(text: String, version: Int = FullCopyFile.SAVE_VERSION) = listOf("wallets", "cardWallets", "state").forEach {
        File(tmp.root, "save/$it").apply { parentFile!!.mkdirs() }.writeBytes("CWCP".toByteArray() + version.toByte() + text.toByteArray())
    }

    private fun load(now: Long, works: Boolean = true) {
        SaveHistory.beforeLoad(now)
        SaveHistory.afterLoad(works, 1, now)
    }

    private fun kept() = SaveHistory.states().map { (it.takenMs - start) / day }

    private fun text(state: SaveHistory.State) = File(tmp.root, "save_history/${state.takenMs}/state").readText().drop(5)

    @Test
    fun oneAWeekIsKeptAndTheNewestFourStay() {
        for (d in 0..40L) {
            save("day $d")
            load(start + d * day)
        }
        assertEquals(listOf(35L, 28L, 21L, 14L), kept())
        assertEquals("day 35", text(SaveHistory.states().first()))
        assertEquals(4, File(tmp.root, "save_history").list()!!.size)
    }

    @Test
    fun aSaveOfAnOlderFormatIsKeptWhateverTheDay() {
        save("before")
        load(start)
        save("older build", version = FullCopyFile.SAVE_VERSION - 1)
        load(start + day)
        assertEquals(listOf(1L, 0L), kept())
        assertEquals("older build", text(SaveHistory.states().first()))
    }

    @Test
    fun aDamagedSaveIsNoStateAndPushesNoneOut() {
        save("good")
        load(start)
        save("bad")
        load(start + 8 * day, works = false)
        assertEquals(listOf(0L), kept())
        // Ended between the copy and the load: the next start begins again.
        SaveHistory.beforeLoad(start + 9 * day)
        assertEquals(listOf(0L), kept())
        save("good again")
        load(start + 9 * day)
        assertEquals(listOf(9L, 0L), kept())
        assertEquals("good again", text(SaveHistory.states().first()))
    }

    @Test
    fun aClockSetBackDoesNotStopIt() {
        save("in the future")
        load(start + 1000 * day)
        save("today")
        load(start)
        assertEquals(listOf(1000L, 0L), kept())
    }

    @Test
    fun nothingIsKeptWithoutASaveOrWhileNoDataIsKept() {
        load(start)
        assertTrue(kept().isEmpty())
        save("private")
        LocalData.set(false)
        load(start)
        assertFalse(File(tmp.root, "save_history").exists())
    }

    /** The first load of a process, as every start makes it. */
    @Test
    fun aStartKeepsTheSaveItReads() {
        class LoadingCore(private val whole: Boolean) : CoreNative {
            override fun staticPrice(symbol: String) = 0.0
            override fun call(verb: String, payload: ByteArray): ByteArray = when (verb) {
                CoreCodec.INIT -> if (whole) "1" else "0"
                CoreCodec.GET_MODES -> "3"
                else -> "0"
            }.encodeToByteArray()
        }
        val before = CoreService.codec
        try {
            save("as it was")
            CoreService.isRunning = false
            CoreService.codec = CoreCodec(LoadingCore(whole = false))
            assertFalse(CoreService.instance.init("", CoreService.savePath))
            assertTrue(kept().isEmpty())
            CoreService.codec = CoreCodec(LoadingCore(whole = true))
            assertTrue(CoreService.instance.init("", CoreService.savePath))
            assertEquals("as it was", text(SaveHistory.states().single()))
        } finally {
            CoreService.codec = before
        }
    }

    @Test
    fun aWipeTakesThemAll() {
        save("one")
        load(start)
        assertTrue(SaveHistory.forget())
        assertFalse(File(tmp.root, "save_history").exists())
    }
}
