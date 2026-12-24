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

    private fun viewModel() = PickViewModel(
        io = dispatcher,
        store = { Path(it.readBytes().decodeToString()) to false },
        undecided = { it.name.startsWith("new") },
        discard = { path, _ -> discarded += path.name },
        importAll = { picks -> imported += picks.map { it.first.name } },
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
}
