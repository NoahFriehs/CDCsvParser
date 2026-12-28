package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.undoName
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.withRestored
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class UndoNameTest {

    @Test
    fun aTitleOfItsOwnIsTheName() {
        assertEquals("BlockPit", undoName("BlockPit", sameTitle = false, "2026-03-05-08-00-00.csv"))
    }

    @Test
    fun twoFilesWithOneTitleAreToldApartByTheirImportTime() {
        val first = undoName("BlockPit", sameTitle = true, "2026-03-05-08-00-00.csv")
        val second = undoName("BlockPit", sameTitle = true, "2026-03-06-09-30-00.csv")
        assertTrue(first.startsWith("BlockPit ("), first)
        assertNotEquals(first, second)
    }

    /** A swiped, then B; both undone in that order. */
    @Test
    fun undoingTwoSwipesBringsBothFilesBack() {
        val all = listOf("B", "A", "C")
        val afterFirst = withRestored(all, shown = listOf("C"), file = "A")
        assertEquals(listOf("A", "C"), afterFirst)
        assertEquals(all, withRestored(all, shown = afterFirst, file = "B"))
    }
}
