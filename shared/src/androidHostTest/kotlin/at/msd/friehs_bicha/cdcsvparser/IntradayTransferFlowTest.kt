package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.DailyPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.withTransferFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.LocalDate

/** The intraday spent flow carries the uncosted transfer legs the daily frames add. */
class IntradayTransferFlowTest {

    @Test
    fun legsLandOnTheirDaysFirstSlotAndSumWithTheLedger() {
        val rows = listOf("2026-12-01 00:00;10.0", "2026-12-01 14:00;5.0")
        val flows = listOf(
            DailyPoint(LocalDate(2026, 12, 1), 40.0),
            DailyPoint(LocalDate(2026, 12, 2), 7.5),
        )
        assertEquals(
            listOf("2026-12-01 00:00;50.0", "2026-12-01 14:00;5.0", "2026-12-02 00:00;7.5"),
            withTransferFlow(rows, flows),
        )
        val total = withTransferFlow(rows, flows).sumOf { it.substringAfter(';').toDouble() }
        assertEquals(15.0 + 47.5, total, 1e-9)
    }

    @Test
    fun noLegsLeaveTheRowsAsTheyAre() {
        val rows = listOf("2026-12-01 14:00;5.0")
        assertEquals(rows, withTransferFlow(rows, emptyList()))
    }
}
