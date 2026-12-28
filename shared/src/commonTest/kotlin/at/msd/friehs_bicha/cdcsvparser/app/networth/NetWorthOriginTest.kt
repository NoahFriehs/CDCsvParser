package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthOrigin.Part
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthOrigin.Split
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Where the net worth came from: both sides equal, no euro in two parts, the same story as "What changed". */
class NetWorthOriginTest {

    private val figures = NetWorthOrigin.Figures(
        portfolioEur = 1_500.0, putIn = Split(600.0, 400.0, 100.0), rewards = Split(50.0, 0.0, 6.0), incomeEur = 60.0, unknownEur = 0.0,
        cryptoEur = 900.0, securitiesEur = 500.0, bankEur = 200.0, assetsEur = 1_000.0, liabilitiesEur = 300.0, estimated = false,
    )

    private fun build(f: NetWorthOrigin.Figures) = NetWorthOrigin.build(f)
    private fun side(o: NetWorthOrigin.Origin, column: Int) = o.model.nodes.filter { it.column == column }.associate { it.label to it.value }

    @Test
    fun taxAboveTheDividendsAndRewardsTakenBackKeepBothSidesEqual() {
        // An accumulating fund: tax withheld, nothing paid out.
        val taxed = build(figures.copy(incomeEur = -36.01))!!
        assertBalanced(taxed)
        assertEquals(null, side(taxed, 0)["INCOME"])
        assertEquals(600.0 + 400.0 + 100.0, taxed.own.total, 1e-9)
        assertBalanced(build(figures.copy(rewards = Split(-20.0, 0.0, 0.0)))!!)
        // The split of the price result adds up to the node.
        assertEquals(side(taxed, 0).getValue("GAIN"), taxed.prices.total, 1e-9)
    }

    private fun assertBalanced(o: NetWorthOrigin.Origin) {
        assertEquals(side(o, 0).values.sum(), side(o, 2).values.sum(), 1e-6)
        assertEquals(o.model.assetsTotal, side(o, 0).values.sum(), 1e-6)
    }

    @Test
    fun incomeIsNoOwnMoneyAndTheGainIsTheRest() {
        val o = build(figures)!!
        assertEquals(mapOf("OWN" to 1_040.0, "REWARDS" to 56.0, "INCOME" to 60.0, "GAIN" to 344.0, "BANK" to 200.0, "ASSETS" to 1_000.0), side(o, 0))
        assertEquals(mapOf("NET" to 2_400.0, "LIABILITIES" to 300.0), side(o, 2))
        assertEquals(Split(250.0, 94.0, 0.0), o.prices)
        assertBalanced(o)
    }

    @Test
    fun aLossAnOverdraftAndMoneyTakenOutStandOnTheRight() {
        val o = build(figures.copy(portfolioEur = 700.0, cryptoEur = 100.0, bankEur = -50.0))!!
        assertEquals(mapOf("NET" to 1_350.0, "LOSS" to 456.0, "LIABILITIES" to 350.0), side(o, 2))
        assertBalanced(o)
        val out = build(figures.copy(putIn = Split(-600.0, 0.0, 0.0), securitiesEur = 0.0))!!
        assertEquals(660.0, side(out, 2)["PAID_OUT"])
        assertBalanced(out)
        assertNull(build(figures.copy(liabilitiesEur = 9_000.0)))
    }

    @Test
    fun aTappedPartSplits() {
        val o = build(figures)!!
        assertEquals(Part.OWN to Split(600.0, 400.0, 40.0), NetWorthOrigin.splitOf(o, listOf("OWN", "hub")))
        assertEquals(Part.GAIN to o.prices, NetWorthOrigin.splitOf(o, listOf("GAIN")))
        assertNull(NetWorthOrigin.splitOf(o, listOf("BANK")))
        assertNull(NetWorthOrigin.splitOf(o, listOf("hub")))
        val coinsOnly = build(figures.copy(putIn = Split(600.0, 0.0, 0.0), rewards = Split(50.0, 0.0, 0.0), incomeEur = 0.0, securitiesEur = 0.0))!!
        assertNull(NetWorthOrigin.splitOf(coinsOnly, listOf("REWARDS")))
    }

    /** Two years with a reward later sold, a dividend bought again, a price rise and a fall. */
    @Test
    fun itAgreesWithWhatChangedOverTheWholeHistory() {
        val today = LocalDate(2026, 3, 1)
        val fund = "IE00B3XXRP09"
        val rows = listOf(
            "EUR;2025-01-01;1000;0", "BTC;2025-01-02;2;0", "EUR;2025-01-02;800;0",
            "BTC;2025-02-01;3;1",                                  // a reward of 1 BTC at 120
            "BTC;2025-06-01;2;1", "EUR;2025-06-01;950;0",          // sold at 150
            "$fund;2025-07-01;10;0", "EUR;2025-07-01;450;0",
            "EUR;2025-09-01;470;0", "$fund;2025-09-02;10.4;0", "EUR;2025-09-02;450;0",   // 20 paid out, bought again
        )
        val history = mapOf(
            "BTC" to listOf(day(2025, 1, 1) to 100.0, day(2025, 2, 1) to 120.0, day(2025, 6, 1) to 150.0, day(2026, 1, 5) to 90.0),
            fund to listOf(day(2025, 7, 1) to 50.0, day(2026, 2, 1) to 60.0),
        )
        val priced = ReturnSeriesBuilder.build(rows, history, emptyMap(), today)
        val totals = priced.totals
        assertEquals(120.0, totals.rewards.values.sum(), 1e-9)
        val value = priced.lines.last().split(';')[2].toDouble()
        val f = NetWorthOrigin.Figures(
            portfolioEur = value, putIn = totals.putIn(0.0), rewards = totals.rewardSplit, incomeEur = 20.0, unknownEur = priced.liveOnlyEur,
            cryptoEur = totals.cryptoEur, securitiesEur = totals.securitiesEur, bankEur = 0.0, assetsEur = 0.0, liabilitiesEur = 0.0, estimated = false,
        )
        val o = build(f)!!
        val years = listOf(2025, 2026).map {
            NetWorthBridge.build(NetWorthBridge.Period(NetWorthBridge.Kind.YEAR, it), today, priced.lines, emptyList(), emptyList(), true, emptyList())!!
        }
        assertEquals(years.sumOf { it.marketEur }, o.prices.total + o.rewards.total, 1e-4)
        assertEquals(years.sumOf { it.putInEur }, o.own.total + o.incomeEur, 1e-4)
        assertEquals(1_000.0, o.own.total, 1e-4)   // the one deposit: neither the dividend nor the reward
        assertBalanced(o)
    }

    private fun day(y: Int, m: Int, d: Int) = LocalDate(y, m, d).toEpochDays()
}
