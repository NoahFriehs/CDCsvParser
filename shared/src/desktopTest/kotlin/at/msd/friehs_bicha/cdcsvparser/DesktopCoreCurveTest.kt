package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Curve beside the Crypto.com card, with the app's own export as the base of the
 * model: the Curve row already stands for one card payment and takes no other.
 */
class DesktopCoreCurveTest {
    private val curve = """
        Date (YYYY-MM-DD as UTC),Merchant,Txn Amount (Funding Card),Txn Currency (Funding Card),Txn Amount (Foreign Spend),Txn Currency (Foreign Spend),Card Name,Card Last 4 Digits,Type,Category,Notes
        2026-03-01 12:00:00,Cafe,3.60,EUR,3.60,EUR,Some Card,1111,Approved,Groceries,
    """.trimIndent() + "\n"

    /** The wallet both shops share takes the name of the first one. */
    private val twoCafes = curve.replace("2026-03-01 12:00:00,Cafe,",
        "2026-02-01 12:00:00,Cafe West,9.00,EUR,9.00,EUR,Some Card,1111,Approved,Groceries,\n2026-03-01 12:00:00,Cafe Central,")

    private fun card(vararg rows: Triple<String, String, String>) =
        "Timestamp (UTC),Transaction Description,Currency,Amount,To Currency,To Amount,Native Currency,Native Amount,Native Amount (in USD),Transaction Kind,Transaction Hash\n" +
            rows.joinToString("") { (day, text, eur) -> "$day 12:00:00,$text,VISA,-$eur,,,EUR,-$eur,-$eur,0,\n" }

    @Test
    fun aPaymentBesideARestoredOwnExportStays() {
        val app = RealCore()
        app.import("2026-04-01-08-00-01.csv", curve, AppType.CurveCard.ordinal)
        app.import(
            "2026-04-01-08-00-02.csv",
            card(Triple("2026-03-01", "CRV*Cafe", "3.60"), Triple("2026-03-04", "CRV*Cafe", "3.60")),
            AppType.CroCard.ordinal,
        )
        assertEquals(7.2, spent())
        val export = CoreService.onCoreThread { CoreService.codec.exportCsv() }.orEmpty()

        app.empty()
        app.import(OWN_EXPORT, export, AppType.OwnExport.ordinal)
        assertEquals(7.2, spent())
        app.import(LATER_CARD, card(Triple("2026-03-20", "Elsewhere", "1.00")), AppType.CroCard.ordinal)
        assertEquals(listOf(OWN_EXPORT, LATER_CARD), ImportPrefs.modelFiles)
        assertEquals(8.2, spent())
    }

    /** Shops of one first word share a card wallet, and the export reads the wallets' copies of the rows. */
    @Test
    fun aShopThatSharesItsWalletKeepsItsMatch() {
        val app = RealCore()
        app.import("2026-04-01-08-00-01.csv", twoCafes, AppType.CurveCard.ordinal)
        app.import("2026-04-01-08-00-02.csv", card(Triple("2026-03-01", "CRV*Cafe Central", "3.60")), AppType.CroCard.ordinal)
        assertEquals(12.6, spent())
        val export = CoreService.onCoreThread { CoreService.codec.exportCsv() }.orEmpty()

        app.empty()
        app.import(OWN_EXPORT, export, AppType.OwnExport.ordinal)
        assertEquals(12.6, spent())
        app.import(LATER_CARD, card(Triple("2026-03-04", "CRV*Cafe Central", "3.60")), AppType.CroCard.ordinal)
        assertEquals(16.2, spent())
    }

    private fun spent(): Double =
        round(CoreService.query("SPEND;ALL").mapNotNull { SpendingLines.parseCategory(it) }.sumOf { it.eur } * 100) / 100

    private companion object {
        const val OWN_EXPORT = "2026-04-01-08-00-03.csv"
        const val LATER_CARD = "2026-04-01-08-00-04.csv"
    }
}
