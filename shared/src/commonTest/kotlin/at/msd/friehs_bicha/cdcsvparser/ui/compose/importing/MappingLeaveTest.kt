package at.msd.friehs_bicha.cdcsvparser.ui.compose.importing

import at.msd.friehs_bicha.cdcsvparser.app.MappingGuess
import kotlin.test.Test
import kotlin.test.assertEquals

class MappingLeaveTest {

    @Test
    fun leavingAsksOnlyAfterAChange() {
        val initial = MappingGuess.guess(listOf("Date;Amount", "2024-01-02;5"), "u1", "My file")
        assertEquals(false, leaveAsks(initial, initial))
        assertEquals(true, leaveAsks(initial.copy(name = "Bank"), initial))
        assertEquals(true, leaveAsks(initial.copy(headerRows = initial.headerRows + 1), initial))
    }
}
