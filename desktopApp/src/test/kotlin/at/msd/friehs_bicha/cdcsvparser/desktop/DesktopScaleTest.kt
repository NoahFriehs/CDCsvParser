package at.msd.friehs_bicha.cdcsvparser.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopScaleTest {
    @Test
    fun aFractionalScaleIsReadFromTheDesktopsDpi() {
        assertEquals(1.6f, DesktopScale.parse("Xcursor.size:\t24\nXft.dpi:\t153.6\n"))
        assertEquals(1f, DesktopScale.parse("Xft.dpi: 72"))
    }

    @Test
    fun nothingSaidOrNonsenseIsNoScale() {
        listOf("", "Xft.antialias: 1", "Xft.dpi: none", "Xft.dpi: 0", "Xft.dpi: NaN").forEach { assertNull(DesktopScale.parse(it), it) }
    }

    @Test
    fun aFirstWindowGrowsWithTheScale() {
        val none = File("/nowhere/window.properties")
        assertEquals(1760f, WindowPlace(none, 1.6f).size.width.value)
        assertEquals(1100f, WindowPlace(none).size.width.value)
    }
}
