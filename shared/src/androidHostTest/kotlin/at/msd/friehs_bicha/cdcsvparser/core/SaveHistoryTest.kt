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
    fun aStateOfAClockThatRanAheadDoesNotStandInTheWay() {
        save("in the future")
        load(start + 1000 * day)
        save("today")
        assertTrue(SaveHistory.keepNow(1, start))
        assertEquals("today", text(SaveHistory.State(start)))
    }

    /** The states of a wrong clock go before the ones of a right one, and the weekly rhythm goes on beside them. */
    @Test
    fun theStatesOfAWrongClockDoNotPushOutTheNewOnes() {
        for (w in 0..3L) {
            save("future $w")
            load(start + (1000 + 7 * w) * day)
        }
        for (d in 0..15L) {
            save("day $d")
            load(start + d * day)
        }
        assertEquals(listOf(1021L, 14L, 7L, 0L), kept())
    }

    /** Nobody starts it again for weeks: the open app makes the weekly one, of a changed save only. */
    @Test
    fun anOpenAppKeepsOneAWeekToo() {
        save("at the start")
        load(start)
        save("day 3")
        assertFalse(SaveHistory.keepIfDue(1, start + 3 * day))
        save("day 7")
        assertTrue(SaveHistory.keepIfDue(1, start + 7 * day))
        assertFalse(SaveHistory.keepIfDue(1, start + 7 * day + 1))
        assertFalse(SaveHistory.keepIfDue(1, start + 14 * day))
        assertEquals(listOf(7L, 0L), kept())
        save("private")
        LocalData.set(false)
        assertFalse(SaveHistory.keepIfDue(1, start + 21 * day))
    }

    @Test
    fun oneSaveIsKeptOnceHoweverOftenItIsRead() {
        for (w in 0..3L) {
            save("week $w")
            load(start + 7 * w * day)
        }
        save("older build", version = FullCopyFile.SAVE_VERSION - 1)
        for (h in 1..4L) load(start + 22 * day + h * 3_600_000)
        assertEquals(listOf(22L, 21L, 14L, 7L), kept())
        // Not even when a week has passed; a changed one is.
        load(start + 40 * day)
        assertEquals(listOf(22L, 21L, 14L, 7L), kept())
        save("used again")
        load(start + 41 * day)
        assertEquals(listOf(41L, 22L, 21L, 14L), kept())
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
