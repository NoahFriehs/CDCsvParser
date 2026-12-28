package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthSankey
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The money-flow Sankey of a period: sides, sign flips, folding and the layout. */
class FlowSankeyTest {

    private val labels = FlowSankey.Labels(
        moneyIn = "Money in", fromSavings = "From savings", saved = "Saved", fees = "Fees", cash = "Cash",
        unnamed = "?", category = { "cat:$it" }, broker = { "broker:$it" }, other = { "Other ($it)" },
    )

    private val jan = YearMonth(2025, 1)
    private val feb = YearMonth(2025, 2)

    private fun f(month: YearMonth, side: String, kind: String, label: String, eur: Double) =
        FlowLines.Flow(month, FlowLines.Side.valueOf(side), FlowLines.FlowKind.valueOf(kind), label, eur)

    /** The hand fixture's January (the core's FS lines). */
    private val january = listOf(
        f(jan, "IN", "INCOME", "Employer GmbH", 3000.0),
        f(jan, "IN", "INCOME", "Bank", 0.12),
        f(jan, "OUT", "CARD", "DINING", 42.5),
        f(jan, "OUT", "SPEND", "Me Savings", 1000.0),
        f(jan, "OUT", "SPEND", "Supermarkt", 45.0),
        f(jan, "OUT", "SPEND", "Streaming AG", 9.99),
        f(jan, "OUT", "FEE", "", 4.9),
        f(jan, "OUT", "CASH", "", 100.0),
        f(jan, "OUT", "INVEST", "tr", 750.0),
        f(jan, "OUT", "SAVE", "", 1047.73),
    )

    private fun sides(r: FlowSankey.Result): Pair<Double, Double> =
        r.model.nodes.filter { it.column == 0 }.sumOf { it.value } to r.model.nodes.filter { it.column == 2 }.sumOf { it.value }

    @Test
    fun aMonthIsSourcesMoneyInAndDestinations() {
        val r = FlowSankey.build(january, labels)!!
        assertEquals(3000.12, r.moneyInEur, 1e-9)
        val (ins, outs) = sides(r)
        assertEquals(r.moneyInEur, ins, 1e-9)
        assertEquals(r.moneyInEur, outs, 1e-9)
        val hub = r.model.nodes.single { it.column == 1 }
        assertEquals("Money in", hub.label)
        assertEquals(SankeyKind.TOTAL, hub.kind)
        // A tapped broker is found by its node.
        val broker = r.model.nodes.single { it.label == "broker:tr" }
        assertEquals(mapOf(broker.id to FlowSankey.Broker("tr", 750.0)), r.brokers)
        // The interest (< 2 %) is the only small source: it stays itself.
        assertEquals(listOf("Employer GmbH", "Bank"), r.model.nodes.filter { it.column == 0 }.map { it.label })
        // Right: spend (largest first), fees + cash, investing, folded small parts, saved last.
        assertEquals(
            listOf("Me Savings", "Cash", "broker:tr", "Other (4)", "Saved"),
            r.model.nodes.filter { it.column == 2 }.map { it.label },
        )
        val other = r.model.nodes.single { it.label == "Other (4)" }
        assertEquals(42.5 + 45.0 + 9.99 + 4.9, other.value, 1e-9)
        assertEquals(SankeyKind.OTHER, other.kind)
        assertEquals(1, r.months)
        assertEquals(0.0, r.ownEur, 0.0)
        assertEquals(0.0, r.fromSavingsEur, 0.0)
        // Every link runs through the hub.
        assertTrue(r.model.links.all { it.to == "hub" || it.from == "hub" })
    }

    @Test
    fun aNegativeSaveIsMoneyFromSavings() {
        val r = FlowSankey.build(
            listOf(
                f(jan, "IN", "INCOME", "Employer", 1000.0),
                f(jan, "OUT", "SPEND", "Car Dealer", 1600.0),
                f(jan, "OUT", "SAVE", "", -600.0),
            ),
            labels,
        )!!
        assertEquals(1600.0, r.moneyInEur, 1e-9)
        val from = r.model.nodes.single { it.kind == SankeyKind.FROM_SAVINGS }
        assertEquals(0, from.column)
        assertEquals(600.0, from.value, 1e-9)
        assertTrue(r.model.nodes.none { it.kind == SankeyKind.SAVED })
        assertEquals(600.0, r.fromSavingsEur, 1e-9)
        val (ins, outs) = sides(r)
        assertEquals(ins, outs, 1e-9)
    }

    @Test
    fun aPeriodSumsItsMonthsAndFlippedPartsChangeSide() {
        // January invests 500 at tr, February takes 800 back: over both months
        // tr paid out 300, a source on the left. The refund over the spend too.
        val r = FlowSankey.build(
            listOf(
                f(jan, "IN", "INCOME", "Employer", 1000.0),
                f(jan, "OUT", "INVEST", "tr", 500.0),
                f(jan, "OUT", "SAVE", "", 500.0),
                f(feb, "IN", "INCOME", "Employer", 1000.0),
                f(feb, "OUT", "INVEST", "tr", -800.0),
                f(feb, "OUT", "SPEND", "Shop", -50.0),
                f(feb, "OUT", "SAVE", "", 1850.0),
                f(feb, "OWN", "INTERNAL", "Savings", 400.0),
            ),
            labels,
        )!!
        assertEquals(2, r.months)
        assertEquals(2350.0, r.moneyInEur, 1e-9)
        val back = r.model.nodes.filter { it.kind == SankeyKind.BACK_IN }.associate { it.label to it.value }
        assertEquals(mapOf("broker:tr" to 300.0, "Shop" to 50.0), back)
        assertEquals(2350.0, r.model.nodes.single { it.kind == SankeyKind.SAVED }.value, 1e-9)
        assertEquals(400.0, r.ownEur, 1e-9)
        val (ins, outs) = sides(r)
        assertEquals(ins, outs, 1e-9)
    }

    @Test
    fun bankSpendShowsTheLargestPartnersTheRestAsOther() {
        val partners = (1..11).map { f(jan, "OUT", "SPEND", "P$it", 100.0 * it) }
        val spent = partners.sumOf { it.eur }
        val r = FlowSankey.build(
            listOf(f(jan, "IN", "INCOME", "Employer", spent)) + partners,
            labels,
        )!!
        val right = r.model.nodes.filter { it.column == 2 }
        // P11..P4 by name; P3..P1 (the three past the cap) folded, with no other small part.
        assertEquals((11 downTo 4).map { "P$it" } + "Other (3)", right.map { it.label })
        assertEquals(600.0, right.last().value, 1e-9)
    }

    @Test
    fun noMoneyInIsNothingToDraw() {
        assertNull(FlowSankey.build(emptyList(), labels))
        assertNull(FlowSankey.build(listOf(f(jan, "OWN", "INTERNAL", "Savings", 10.0)), labels))
    }

    @Test
    fun threeColumnLayoutKeepsTheSourcesOnTheHub() {
        val r = FlowSankey.build(january, labels)!!
        val layout = NetWorthSankey.layout(r.model, 300f, 240f, 10f, 6f, 4f, columns = 3)
        val hub = layout.rects.getValue("hub")
        assertEquals(145f, hub.left, 0.01f)   // the middle of (300 - 10)
        val right = r.model.nodes.filter { it.column == 2 }.map { layout.rects.getValue(it.id) }
        assertTrue(right.all { it.left == 290f })
        assertTrue(layout.rects.values.all { it.bottom <= 240.01f })
        val sources = r.model.nodes.filter { it.column == 0 }.map { layout.rects.getValue(it.id) }
        assertEquals(hub.top, sources.first().top, 0.01f)
        // As thick together as the hub: only the gaps between them reach below it.
        assertEquals(hub.bottom - hub.top, sources.map { it.bottom - it.top }.sum(), 0.01f)
        assertEquals(hub.bottom + 4f * (sources.size - 1), sources.last().bottom, 0.01f)
        assertEquals(r.model.links.size, layout.bands.size)
    }
}
