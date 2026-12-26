package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.io.files.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A pick is carried to its import (or its question) without any screen watching. */
@OptIn(ExperimentalCoroutinesApi::class)
class PickViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val discarded = mutableListOf<String>()
    private val imported = mutableListOf<List<String>>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** A picked file whose bytes are its name; "bad" cannot be read, "new…" is of an unknown type. */
    private fun file(name: String) = PickedFile { if (name == "bad") error("no stream") else name.encodeToByteArray() }

    private var kept: PickQuestion? = null
    private val open = object : OpenPick {
        override fun load() = kept
        override fun save(question: PickQuestion?) {
            kept = question
        }
    }

    private fun viewModel() = PickViewModel(
        io = dispatcher,
        store = { Path(it.readBytes().decodeToString()) to false },
        undecided = { it.name.startsWith("new") },
        discard = { path, _ -> discarded += path.name },
        importAll = { picks -> imported += picks.map { it.first.name } },
        open = open,
    )

    @Test
    fun severalFilesAreImportedTogetherAndTheRestIsCounted() = runTest(dispatcher) {
        val vm = viewModel()
        vm.picked(listOf(file("a"), file("bad"), file("new1"), file("b")))
        assertTrue(vm.reading)
        advanceUntilIdle()
        assertEquals(listOf(listOf("a", "b")), imported)
        assertEquals(listOf("new1"), discarded)
        assertEquals(PickResult(failed = 1, unknown = 1, started = true), vm.result)
        vm.consumed()
        assertNull(vm.result)
    }

    @Test
    fun oneUnknownFileAsksAndACancelDropsIt() = runTest(dispatcher) {
        val vm = viewModel()
        vm.picked(listOf(file("new1")))
        advanceUntilIdle()
        val draft = vm.question!!.draftId
        assertTrue(discarded.isEmpty())
        vm.askType()
        assertTrue(vm.question!!.askType)
        assertEquals(draft, vm.question!!.draftId)
        vm.cancel()
        assertEquals(listOf("new1"), discarded)
        assertNull(vm.question)
    }

    @Test
    fun anOpenQuestionIsAskedAgainByTheNextProcess() = runTest(dispatcher) {
        val first = viewModel()
        first.picked(listOf(file("new1")))
        advanceUntilIdle()
        first.askType()
        val asked = first.question
        val second = viewModel()
        advanceUntilIdle()
        assertEquals(asked, second.question)
        second.cancel()
        assertEquals(listOf("new1"), discarded)
        val third = viewModel()
        advanceUntilIdle()
        assertNull(third.question)
    }

    /** The type check of the kept question waits for the core while the user already picks the next file. */
    @Test
    fun aQuestionKeptFromBeforeIsAskedAfterTheNewOne() = runTest(dispatcher) {
        kept = PickQuestion(Path("newA"), dedup = false)
        val vm = viewModel()
        vm.picked(listOf(file("newB")))
        advanceUntilIdle()
        assertEquals("newB", vm.question!!.file.name)
        vm.cancel()
        assertEquals("newA", vm.question!!.file.name)
        assertEquals("newA", kept!!.file.name)
        vm.cancel()
        assertNull(vm.question)
        assertNull(kept)
        assertEquals(listOf("newB", "newA"), discarded)
    }

    @Test
    fun aQuestionKeptFromBeforeIsAskedAfterAKnownFile() = runTest(dispatcher) {
        kept = PickQuestion(Path("newA"), dedup = false)
        val vm = viewModel()
        vm.picked(listOf(file("a")))
        advanceUntilIdle()
        assertEquals(listOf(listOf("a")), imported)
        assertEquals("newA", vm.question!!.file.name)
    }

    @Test
    fun aQuestionTheContentDecidesByNowIsNotAskedAgain() = runTest(dispatcher) {
        kept = PickQuestion(Path("a"), dedup = false)
        val vm = viewModel()
        advanceUntilIdle()
        assertNull(vm.question)
        assertNull(kept)
        assertTrue(discarded.isEmpty())
    }

    @Test
    fun theStoredQuestionReadsBack() {
        val q = PickQuestion(Path("2026-12-25-20-00-00.csv"), dedup = true, askType = true, draftId = "u1")
        val back = StoredOpenPick.decode(StoredOpenPick.encode(q), Path("files"))!!
        assertEquals(q.file.name, back.file.name)
        assertEquals(q.copy(file = back.file), back)
        assertNull(StoredOpenPick.decode("x", Path("files")))
    }
}
