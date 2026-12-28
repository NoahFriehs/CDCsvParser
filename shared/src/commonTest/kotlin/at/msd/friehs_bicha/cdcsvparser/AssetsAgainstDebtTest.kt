package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.AssetsAgainstDebt
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.assetsAgainstDebt
import kotlin.test.Test
import kotlin.test.assertEquals

class AssetsAgainstDebtTest {

    /** Coins 1000, bank -5000: the bars must add up to the net worth of -4000 above them. */
    @Test
    fun anOverdrawnBankAccountIsDebt() {
        val snapshot = NetWorthSnapshot.parse("NW;-4000;0;0;-4000")!!
        assertEquals(AssetsAgainstDebt(1000.0, 5000.0), assetsAgainstDebt(snapshot, bankEur = -5000.0))
        val more = NetWorthSnapshot.parse("NW;-4000;3000;200;-1200")!!
        assertEquals(AssetsAgainstDebt(4000.0, 5200.0), assetsAgainstDebt(more, bankEur = -5000.0))
        val loan = NetWorthSnapshot.parse("NW;1500;0;9000;-7500")!!
        assertEquals(AssetsAgainstDebt(1500.0, 9000.0), assetsAgainstDebt(loan, bankEur = 500.0))
    }
}
