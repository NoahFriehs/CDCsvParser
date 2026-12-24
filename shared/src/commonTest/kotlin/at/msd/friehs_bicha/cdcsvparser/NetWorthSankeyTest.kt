package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthSankey
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NetWorthSankeyTest {

    private val labels = NetWorthSankey.Labels(
        crypto = "Crypto", stocks = "Stocks", cash = "Cash", otherAssets = "Other assets",
        assets = "Assets", netWorth = "Net worth", shortfall = "Shortfall", other = { "Other ($it)" },
    )

    private fun build(
        tracked: Double = 0.0,
        cash: Double = 0.0,
        crypto: Map<String, Double> = emptyMap(),
        stocks: List<Pair<String, Double>> = emptyList(),
        other: List<Pair<String, Double>> = emptyList(),
        loans: List<Pair<String, Double>> = emptyList(),
    ) = NetWorthSankey.build(tracked, cash, crypto, stocks, other, loans, labels)

    @Test
    fun cryptoTakesTheCoreTotalSplitByTheCoinProportions() {
        // Core tracked 150 = 50 cash + 100 crypto; the cache values say 3:1.
        val m = build(tracked = 150.0, cash = 50.0, crypto = mapOf("BTC" to 30.0, "ETH" to 10.0))!!
        val crypto = m.nodes.single { it.id == "class:CRYPTO" }
        assertEquals(100.0, crypto.value, 1e-9)
        assertEquals(75.0, m.nodes.single { it.label == "BTC" }.value, 1e-9)
        assertEquals(25.0, m.nodes.single { it.label == "ETH" }.value, 1e-9)
        assertEquals(50.0, m.nodes.single { it.kind == SankeyKind.CASH }.value, 1e-9)
        assertEquals(150.0, m.assetsTotal, 1e-9)
        assertEquals(150.0, m.nodes.single { it.kind == SankeyKind.NET }.value, 1e-9)
    }

    @Test
    fun securitiesInTheCoreTotalAreNotCountedAsCryptoAgain() {
        // A securities-only statement: the core's tracked total = the ETF
        // wallets + the cash. No coin is held, so there is no crypto class.
        val m = build(
            tracked = 8163.45,
            cash = 4295.87,
            stocks = listOf("ETF A" to 2000.0, "ETF B" to 1867.58),
            loans = listOf("Loan" to 1000.0),
        )!!
        assertTrue(m.nodes.none { it.kind == SankeyKind.CRYPTO })
        assertEquals(8163.45, m.assetsTotal, 1e-6)
        assertEquals(7163.45, m.nodes.single { it.kind == SankeyKind.NET }.value, 1e-6)
    }

    @Test
    fun cryptoNextToSecuritiesTakesOnlyTheRest() {
        val m = build(
            tracked = 1500.0,
            cash = 100.0,
            crypto = mapOf("BTC" to 400.0),
            stocks = listOf("ETF" to 1000.0),
        )!!
        assertEquals(400.0, m.nodes.single { it.id == "class:CRYPTO" }.value, 1e-9)
        assertEquals(1000.0, m.nodes.single { it.id == "class:STOCKS" }.value, 1e-9)
        assertEquals(1500.0, m.assetsTotal, 1e-9)
    }

    @Test
    fun liabilitiesAndTheNetWorthShareTheAssets() {
        val m = build(stocks = listOf("VWCE" to 600.0), other = listOf("Car" to 400.0), loans = listOf("Loan" to 300.0))!!
        assertEquals(1000.0, m.assetsTotal, 1e-9)
        assertEquals(700.0, m.nodes.single { it.kind == SankeyKind.NET }.value, 1e-9)
        assertEquals(300.0, m.links.single { it.to == "loan:0" }.value, 1e-9)
        assertTrue(m.nodes.none { it.kind == SankeyKind.SHORTFALL })
    }

    @Test
    fun smallHoldingsFoldIntoOneOtherNodePerClass() {
        val m = build(
            tracked = 1000.0,
            crypto = mapOf("BTC" to 970.0, "A" to 10.0, "B" to 10.0, "C" to 10.0),
        )!!
        val holdings = m.nodes.filter { it.column == 0 }.map { it.label }
        assertEquals(listOf("BTC", "Other (3)"), holdings)
        assertEquals(30.0, m.nodes.single { it.label == "Other (3)" }.value, 1e-9)
    }

    @Test
    fun aNegativeNetWorthDrawsAShortfallIntoTheLoans() {
        val m = build(stocks = listOf("VWCE" to 400.0), loans = listOf("A" to 600.0, "B" to 400.0))!!
        assertTrue(m.nodes.none { it.kind == SankeyKind.NET })
        assertEquals(600.0, m.nodes.single { it.kind == SankeyKind.SHORTFALL }.value, 1e-9)
        // Each loan: covered by the assets pro rata, the rest from the shortfall.
        assertEquals(240.0, m.links.single { it.from == "total" && it.to == "loan:0" }.value, 1e-9)
        assertEquals(360.0, m.links.single { it.from == "shortfall" && it.to == "loan:0" }.value, 1e-9)
        val loanIn = m.links.filter { it.to == "loan:1" }.sumOf { it.value }
        assertEquals(400.0, loanIn, 1e-9)
    }

    @Test
    fun nothingToDrawIsNull() {
        assertNull(build())
        assertNull(build(tracked = -20.0, cash = 0.0))
    }

    @Test
    fun layoutSharesOneScaleSoBandsKeepTheirThickness() {
        val m = build(tracked = 150.0, cash = 50.0, crypto = mapOf("BTC" to 3.0, "ETH" to 1.0), loans = listOf("Loan" to 50.0))!!
        val layout = NetWorthSankey.layout(m, width = 300f, height = 200f, nodeWidth = 10f, gap = 8f)
        for (band in layout.bands) {
            val from = layout.rects.getValue(band.link.from)
            val to = layout.rects.getValue(band.link.to)
            assertTrue(band.y0 - band.thickness / 2f >= from.top - 0.01f)
            assertTrue(band.y1 + band.thickness / 2f <= to.bottom + 0.01f)
        }
        // Everything fits the canvas height.
        assertTrue(layout.rects.values.all { it.bottom <= 200.01f })
        // Holdings start at their class node.
        assertEquals(layout.rects.getValue("class:CRYPTO").top, layout.rects.getValue("holding:CRYPTO:0").top, 0.01f)
    }

    @Test
    fun holdingsWithGapsStayInsideTheirClass() {
        val m = build(tracked = 100.0, crypto = mapOf("BTC" to 90.0, "ETH" to 10.0))!!
        val layout = NetWorthSankey.layout(m, 300f, 200f, 10f, gap = 12f, holdingGap = 8f)
        val cls = layout.rects.getValue("class:CRYPTO")
        val last = layout.rects.values.filter { it.left == 0f }.maxOf { it.bottom }
        assertTrue(last <= cls.bottom + 0.01f, "holdings overflow the class: $last > ${cls.bottom}")
    }

    @Test
    fun bandHitTestFollowsTheCurve() {
        val m = build(stocks = listOf("VWCE" to 100.0))!!
        val layout = NetWorthSankey.layout(m, 300f, 100f, 10f, 8f)
        val band = layout.bands.first { it.link.from == "class:STOCKS" }
        val midX = (band.x0 + band.x1) / 2f
        val midY = (band.y0 + band.y1) / 2f
        assertNotNull(NetWorthSankey.bandAt(listOf(band), midX, midY))
        assertNull(NetWorthSankey.bandAt(listOf(band), midX, midY + band.thickness))
    }

    /** Coins 10,000, bank -3,000: the coins keep their size, the overdraft is a debt. */
    @Test
    fun anOverdrawnBankIsADebtAndNotASmallerCoin() {
        val m = build(tracked = 7000.0, cash = -3000.0, crypto = mapOf("BTC" to 10000.0))!!
        assertEquals(10000.0, m.nodes.single { it.id == "class:CRYPTO" }.value, 1e-9)
        assertEquals(7000.0, m.nodes.single { it.kind == SankeyKind.NET }.value, 1e-9)
        assertEquals(3000.0, m.links.single { it.to == "loan:0" }.value, 1e-9)
        assertEquals("Cash", m.nodes.single { it.id == "loan:0" }.label)
    }
}
