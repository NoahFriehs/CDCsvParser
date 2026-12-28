package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.MovedCoins
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.toEpochSecond
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.withTransferFlow
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** The intraday spent flow carries the uncosted transfer legs the daily frames add. */
class IntradayTransferFlowTest {

    @Test
    fun legsLandOnTheirDaysFirstSlotAndSumWithTheLedger() {
        val rows = listOf("2026-12-01 00:00;10.0", "2026-12-01 14:00;5.0")
        val flows = listOf(
            MovedCoins("BTC", LocalDate(2026, 12, 1), 40.0),
            MovedCoins("BTC", LocalDate(2026, 12, 2), 7.5),
        )
        assertEquals(
            listOf("2026-12-01 00:00;50.0", "2026-12-01 14:00;5.0", "2026-12-02 00:00;7.5"),
            withTransferFlow(rows, flows),
        )
        val total = withTransferFlow(rows, flows).sumOf { it.substringAfter(';').toDouble() }
        assertEquals(15.0 + 47.5, total, 1e-9)
    }

    private val start = toEpochSecond("2026-12-01 00:00")

    private fun flowOf(value: Double, vararg wallet: String) = withTransferFlow(
        emptyList(), listOf(MovedCoins("BTC", LocalDate(2026, 12, 1), value)), wallet.toList(), start,
    )

    /** Booked at midnight, 1 BTC that arrives at 18:00 read as a loss of its whole value until then. */
    @Test
    fun aCoinIsPaidForInTheSlotItArrivesIn() {
        assertEquals(listOf("2026-12-01 18:00;1000.0"), flowOf(1000.0, "BTC;2026-12-01 18:00;1.0;0.0"))
        // The position held before is no arrival, another coin's rows and the next day's say nothing.
        assertEquals(
            listOf("2026-12-01 18:00;1000.0"),
            flowOf(1000.0, "BTC;2026-12-01 00:00;10.0;0.0", "ETH;2026-12-01 06:00;5.0;0.0", "BTC;2026-12-01 18:00;11.0;0.0", "BTC;2026-12-02 06:00;12.0;0.0"),
        )
    }

    @Test
    fun aWithdrawalLeavesInItsOwnSlot() {
        assertEquals(
            listOf("2026-12-01 12:00;-500.0"),
            flowOf(-500.0, "BTC;2026-12-01 00:00;1.0;0.0", "BTC;2026-12-01 06:00;1.5;0.0", "BTC;2026-12-01 12:00;1.0;0.0"),
        )
    }

    @Test
    fun severalArrivalsShareTheDaysCost() {
        assertEquals(
            listOf("2026-12-01 06:00;250.0", "2026-12-01 18:00;750.0"),
            flowOf(1000.0, "BTC;2026-12-01 06:00;1.0;0.0", "BTC;2026-12-01 18:00;4.0;0.0"),
        )
    }

    @Test
    fun noLegsLeaveTheRowsAsTheyAre() {
        val rows = listOf("2026-12-01 14:00;5.0")
        assertEquals(rows, withTransferFlow(rows, emptyList()))
    }
}
