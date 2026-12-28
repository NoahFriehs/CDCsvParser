package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ListDetail
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalOpenRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.OpenRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

class DesktopListDetailTest {
    private var open by mutableStateOf<Int?>(7)
    private var movedTo by mutableStateOf<Int?>(null)
    private val pages = mutableListOf<Int>()
    private var beside: Boolean? = null
    private var marked: Int? = null
    private var detail: Int? = null

    /** Where the detail was scrolled to. */
    private var place: MutableIntState? = null

    /** The page's own life: on show = RESUMED, another page over it = below. */
    private val page = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    private var frame = 0L

    private suspend fun ImageComposeScene.settle(width: Int) {
        constraints = Constraints(maxWidth = width, maxHeight = 800)
        repeat(6) {
            render(frame++ * 16_000_000L)
            delay(10)
        }
    }

    private fun scene(act: suspend ImageComposeScene.() -> Unit) = runBlocking(Dispatchers.Main) {
        page.lifecycle.currentState = Lifecycle.State.RESUMED
        val scene = ImageComposeScene(1200, 800, Density(1f)) {
            CompositionLocalProvider(LocalLifecycleOwner provides page) {
                detail = null
                ListDetail(
                    open = open,
                    rowOf = { OpenRow(movedTo ?: it) },
                    onNarrow = {
                        pages += movedTo ?: it
                        open = null
                    },
                    onClose = { open = null },
                    title = "",
                    list = {
                        beside = it
                        marked = LocalOpenRow.current?.id
                        Box(Modifier.fillMaxSize())
                    },
                ) {
                    detail = it
                    place = rememberSaveable { mutableIntStateOf(0) }
                }
            }
        }
        try {
            scene.act()
        } finally {
            scene.close()
        }
    }

    @Test
    fun aWindowThatGetsTooNarrowOpensTheEntryAsItsOwnPage() = scene {
        settle(1200)
        assertEquals(listOf<Any?>(true, 7, 7, 0), listOf(beside, marked, detail, pages.size))
        settle(800)
        assertEquals(false, beside)
        assertEquals(listOf(7), pages)
        // Wide again: nothing comes back by itself.
        settle(1200)
        assertEquals(listOf<Any?>(true, null, 1), listOf(beside, marked, pages.size))
    }

    @Test
    fun aDetailThatMovedOnIsMarkedAndHandedOverAsWhatItShows() = scene {
        settle(1200)
        movedTo = 9
        settle(1200)
        // The same pane, another row.
        assertEquals(listOf<Any?>(9, 7), listOf(marked, detail))
        settle(800)
        assertEquals(listOf(9), pages)
    }

    @Test
    fun anotherPageOverItIsNoNarrowWindow() = scene {
        settle(1200)
        // A transaction opens: its page is narrow, and this one is measured with it once more while it leaves.
        page.lifecycle.currentState = Lifecycle.State.STARTED
        settle(800)
        assertEquals(emptyList(), pages)
        // Back: the position still stands beside the list.
        settle(1200)
        page.lifecycle.currentState = Lifecycle.State.RESUMED
        settle(1200)
        assertEquals(listOf<Any?>(true, 7, 0), listOf(beside, marked, pages.size))
    }

    @Test
    fun aWindowNarrowedUnderAnotherPageOpensTheEntryOnReturn() = scene {
        settle(1200)
        page.lifecycle.currentState = Lifecycle.State.STARTED
        settle(800)
        page.lifecycle.currentState = Lifecycle.State.RESUMED
        settle(800)
        assertEquals(listOf(7), pages)
    }

    @Test
    fun theDetailStaysWhereItWasScrolledTo() = scene {
        settle(1200)
        place!!.intValue = 5
        page.lifecycle.currentState = Lifecycle.State.STARTED
        settle(800)
        settle(1200)
        page.lifecycle.currentState = Lifecycle.State.RESUMED
        settle(1200)
        assertEquals(5, place!!.intValue)
        // Another entry, and the same one picked anew, start at the top.
        open = 8
        settle(1200)
        assertEquals(0, place!!.intValue)
        open = 7
        settle(1200)
        assertEquals(0, place!!.intValue)
    }

    private class Rows : ViewModel() {
        var cleared = false
        override fun onCleared() { cleared = true }
    }

    @Test
    fun theDetailKeepsItsDataWhileAnotherPageIsOpen() = runBlocking(Dispatchers.Main) {
        val entry = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        page.lifecycle.currentState = Lifecycle.State.RESUMED
        var shown by mutableStateOf(true)
        var rows: Rows? = null
        val scene = ImageComposeScene(1200, 800, Density(1f)) {
            CompositionLocalProvider(LocalLifecycleOwner provides page, LocalViewModelStoreOwner provides entry) {
                if (shown) ListDetail(open, { OpenRow(it) }, onNarrow = {}, onClose = { open = null }, title = "", list = {}) { rows = viewModel { Rows() } }
            }
        }
        try {
            scene.settle(1200)
            val first = rows!!
            shown = false
            scene.settle(1200)
            shown = true
            rows = null
            scene.settle(1200)
            assertTrue(rows === first && !first.cleared, "a list scrolled down starts at its top without its rows")
            // Another entry has data of its own; the one before is let go.
            open = 8
            scene.settle(1200)
            assertTrue(rows !== first && first.cleared)
            val second = rows!!
            open = null
            scene.settle(1200)
            assertTrue(second.cleared, "closed")
        } finally {
            scene.close()
        }
    }
}
