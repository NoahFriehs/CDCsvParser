package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotPosition
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** An opened asset class: places on the left, positions on the right, both sides equal. */
class ClassFlowTest {

    private val labels = ClassFlow.Labels("Class", "Missing", "Overdrawn", { "p:${it.depot}" }, { "Other ($it)" })

    private fun pos(currency: String, eur: Double?, name: String = currency) =
        DepotPosition(1, currency, name, if ((eur ?: 0.0) < 0) -1.0 else 1.0, eur)

    private fun side(m: SankeyModel, column: Int) = m.nodes.filter { it.column == column }.map { it.label to it.value }

    private fun assertBalanced(m: SankeyModel) {
        assertEquals(m.assetsTotal, m.nodes.filter { it.column == 0 }.sumOf { it.value }, 1e-6)
        assertEquals(m.assetsTotal, m.nodes.filter { it.column == 2 }.sumOf { it.value }, 1e-6)
    }

    private val isin = "IE00B3XXRP09"
    private val places = listOf(
        DepotRow("kraken", listOf(pos("BTC", 300.0), pos("ETH", 50.0), pos("EUR", 40.0), pos("AI", null))),
        DepotRow("Cold", listOf(pos("BTC", 100.0), pos("ETH", -20.0))),
        DepotRow("tr", listOf(pos(isin, 700.0, "World ETF"), pos("EUR", 60.0))),
        DepotRow("Giro", listOf(pos("Giro", 500.0)), isBank = true),
    )

    @Test
    fun aPlaceBelowZeroIsNamedAndNotScaledAway() {
        val m = ClassFlow.build(SankeyKind.CRYPTO, places, labels)!!
        assertEquals(listOf("p:kraken" to 350.0, "p:Cold" to 100.0), side(m, 0))
        assertEquals(listOf("BTC" to 400.0, "ETH" to 30.0, "Missing" to 20.0), side(m, 2))
        assertBalanced(m)
    }

    @Test
    fun securitiesCarryTheirNamesAndTheBankIsEur() {
        assertEquals(listOf("World ETF" to 700.0), side(ClassFlow.build(SankeyKind.STOCKS, places, labels)!!, 2))
        val cash = ClassFlow.build(SankeyKind.CASH, places, labels)!!
        assertEquals(listOf("p:Giro" to 500.0, "p:tr" to 60.0, "p:kraken" to 40.0), side(cash, 0))
        assertEquals(listOf("EUR" to 600.0), side(cash, 2))
    }

    @Test
    fun anOverdrawnAccountIsNoMissingRow() {
        val m = ClassFlow.build(SankeyKind.CASH, places + DepotRow("Visa", listOf(pos("Visa", -150.0)), isBank = true), labels)!!
        assertEquals(listOf("EUR" to 450.0, "Overdrawn" to 150.0), side(m, 2))
        assertBalanced(m)
        // More debt than money: what the places hold is all there is to draw.
        val deep = ClassFlow.build(SankeyKind.CASH, places + DepotRow("Visa", listOf(pos("Visa", -900.0)), isBank = true), labels)!!
        assertEquals(listOf("Overdrawn" to 600.0), side(deep, 2))
    }

    @Test
    fun smallOnesFoldOnBothSides() {
        val many = listOf(DepotRow("a", listOf(pos("BTC", 980.0)))) + (1..3).map { DepotRow("s$it", listOf(pos("C$it", 5.0))) }
        val m = ClassFlow.build(SankeyKind.CRYPTO, many, labels)!!
        assertEquals(listOf("p:a" to 980.0, "Other (3)" to 15.0), side(m, 0))
        assertEquals(listOf("BTC" to 980.0, "Other (3)" to 15.0), side(m, 2))
    }

    @Test
    fun nothingPricedIsNoDiagram() {
        assertNull(ClassFlow.build(SankeyKind.CRYPTO, listOf(DepotRow("a", listOf(pos("AI", null)))), labels))
        assertNull(ClassFlow.build(SankeyKind.STOCKS, emptyList(), labels))
    }

    @Test
    fun aTapOnAClassItsHoldingsOrTheirBandsOpensIt() {
        assertEquals(SankeyKind.CRYPTO, ClassFlow.kindOf(listOf("class:CRYPTO")))
        assertEquals(SankeyKind.STOCKS, ClassFlow.kindOf(listOf("holding:STOCKS:3")))
        assertEquals(SankeyKind.CASH, ClassFlow.kindOf(listOf("class:CASH", "total")))
        for (ids in listOf(listOf("class:OTHER_ASSETS"), listOf("total", "net"), listOf("loan:0"), emptyList())) assertNull(ClassFlow.kindOf(ids))
    }
}
