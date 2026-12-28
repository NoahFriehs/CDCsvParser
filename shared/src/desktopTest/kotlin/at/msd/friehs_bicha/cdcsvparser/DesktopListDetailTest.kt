package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ListDetail
import at.msd.friehs_bicha.cdcsvparser.ui.compose.LocalOpenRow
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PcSettings
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopListDetailTest {
    private var before: PcSettings? = null

    @BeforeTest
    fun onAPc() {
        before = pcSettings
        pcSettings = PcSettings("/nowhere")
    }

    @AfterTest
    fun asItWas() {
        pcSettings = before
    }

    @Test
    fun aWindowThatGetsTooNarrowOpensTheEntryAsItsOwnPage() {
        var open by mutableStateOf<Int?>(7)
        val pages = mutableListOf<Int>()
        var beside: Boolean? = null
        var marked: Int? = null
        var detail: Int? = null
        val scene = ImageComposeScene(1200, 800, Density(1f)) {
            detail = null
            ListDetail(
                open = open,
                rowOf = { it },
                onNarrow = {
                    pages += it
                    open = null
                },
                onClose = { open = null },
                title = "",
                list = {
                    beside = it
                    marked = LocalOpenRow.current
                    Box(Modifier.fillMaxSize())
                },
            ) { detail = it }
        }
        try {
            fun frames(from: Int) = repeat(5) { scene.render((from + it) * 16_000_000L) }
            frames(0)
            assertEquals(listOf<Any?>(true, 7, 7, 0), listOf(beside, marked, detail, pages.size))
            scene.constraints = Constraints(maxWidth = 800, maxHeight = 800)
            frames(10)
            assertEquals(false, beside)
            assertEquals(listOf(7), pages)
            // Wide again: nothing comes back by itself.
            scene.constraints = Constraints(maxWidth = 1200, maxHeight = 800)
            frames(20)
            assertEquals(listOf<Any?>(true, null, 1), listOf(beside, marked, pages.size))
        } finally {
            scene.close()
        }
    }
}
