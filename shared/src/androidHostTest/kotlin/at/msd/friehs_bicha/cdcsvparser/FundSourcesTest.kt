package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.price.FundHoldings
import at.msd.friehs_bicha.cdcsvparser.price.FundSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The issuers' holdings replies (recorded 2026-12-08, trimmed) parsed and summarized for the look-through. */
class FundSourcesTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("funds/$name")) { name }.readText()

    @Test
    fun amundiPhysicalKeepsEquitiesOnly() {
        val (swap, holdings) = requireNotNull(FundSources.parseAmundi(fixture("amundi_physical.json")))
        assertFalse(swap)
        // Four equities; the two cash lines are left out (their weight becomes OTHER in the core).
        assertEquals(4, holdings.size)
        assertEquals("US0378331005", holdings[0].isin)
        assertEquals(5.076392924226786, holdings[0].weightPct, 1e-9)
        assertEquals("US", holdings[0].country)
        assertEquals("Information Technology", holdings[0].sector)
    }

    @Test
    fun amundiSwapFundIsMarkedAndGetsNoComposition() {
        val (swap, holdings) = requireNotNull(FundSources.parseAmundi(fixture("amundi_swap.json")))
        assertTrue(swap)
        val fund = FundSources.summarize("LU1829220216", FundSources.Issuer.AMUNDI, 100, swap, holdings)
        assertFalse(fund.hasData)
        assertEquals("", FundSources.fcLines(listOf(fund)))
    }

    @Test
    fun amundiUnknownFund() {
        assertNull(FundSources.parseAmundi("""{"products":[]}"""))
        assertNull(FundSources.parseAmundi("not json"))
    }

    @Test
    fun xtrackersCsvWithIcbSectorsMappedToGics() {
        val holdings = FundSources.parseXtrackers(fixture("xtrackers_constituents.txt"))
        assertEquals(5, holdings.size)
        assertEquals("NL0010273215", holdings[0].isin)
        assertEquals("NL", holdings[0].country)
        assertEquals("Information Technology", holdings[0].sector)
        assertEquals(8.60158206, holdings[0].weightPct, 1e-9)
        assertTrue(FundSources.parseXtrackers("<html>maintenance</html>").isEmpty())
    }

    @Test
    fun vanguardPageAndItsNextKey() {
        val (holdings, next) = requireNotNull(FundSources.parseVanguard(fixture("vanguard_page.json")))
        assertEquals(4, holdings.size)
        assertEquals(4.74363, holdings[0].weightPct, 1e-9)
        assertEquals("US", holdings[0].country)
        assertTrue(next!!.contains("fundBorHoldings-9679"))
        assertNull(FundSources.parseVanguard("""{"errors":[{"message":"x"}]}"""))
        // The next page's key travels as a JSON string inside the request.
        assertTrue(FundSources.vanguardRequest("9679", next).contains("\"lastItemKey\":\"{\\\"pkey\\\""))
    }

    @Test
    fun summaryAndCoreLines() {
        val holdings = FundSources.parseXtrackers(fixture("xtrackers_constituents.txt"))
        val fund = FundSources.summarize("LU0380865021", FundSources.Issuer.XTRACKERS, 100, false, holdings)
        assertTrue(fund.hasData)
        assertEquals(4.43187319 + 4.19827292 + 3.9601703, fund.countries.getValue("DE"), 1e-6)
        assertEquals(8.60158206 + 4.19827292, fund.sectors.getValue("Information Technology"), 1e-6)
        assertEquals("NL0010273215", fund.top.first().key)
        val lines = FundSources.fcLines(listOf(fund)).split('|')
        assertTrue(lines.contains("FC;LU0380865021;COUNTRY;NL;8.601582"))
        assertTrue(lines.contains("FC;LU0380865021;HOLDING;NL0010273215;8.601582"))
        assertTrue(lines.contains("FC;LU0380865021;SECTOR;Energy;4.140478"))
        assertEquals("ASML HOLDING", FundSources.holdingNames(listOf(fund))["NL0010273215"])
    }

    @Test
    fun countryNamesAndSectors() {
        assertEquals("US", FundSources.countryCode("United States"))
        assertEquals("GB", FundSources.countryCode("United Kingdom"))
        assertEquals("KR", FundSources.countryCode("South Korea"))
        assertEquals("AE", FundSources.countryCode("UAE"))
        assertEquals("HK", FundSources.countryCode("Hong Kong"))
        assertEquals("TR", FundSources.countryCode("Turkey"))
        assertEquals("CZ", FundSources.countryCode("Czech Republic"))
        assertNull(FundSources.countryCode("Supranationals"))
        assertNull(FundSources.countryCode(null))
        assertEquals("Communication Services", FundSources.sector("Telecommunications"))
        assertNull(FundSources.sector("unknown"))
    }

    @Test
    fun refreshIsDueMonthlyAndRetriesAFailureOnceADay() {
        val fresh = FundSources.Fund("IE00BK5BQT80", FundSources.Issuer.VANGUARD, fetchedDay = 100, lastTryDay = 100)
        assertTrue(FundHoldings.isDue(null, 100))
        assertFalse(FundHoldings.isDue(fresh, 101))
        assertFalse(FundHoldings.isDue(fresh, 129))
        assertTrue(FundHoldings.isDue(fresh, 130))
        val failed = fresh.copy(failures = 1, lastTryDay = 131)
        assertFalse(FundHoldings.isDue(failed, 131))
        assertTrue(FundHoldings.isDue(failed, 132))
    }

    /** A world fund holds thousands: cut to its largest, most of it read as "other". */
    @Test
    fun everyHoldingOfAFundIsKept() {
        val holdings = (1..400).map { FundSources.Holding("US%010d".format(it), "Company $it", 0.25, "US", "Energy") }
        val fund = FundSources.summarize("IE00BK5BQT80", FundSources.Issuer.VANGUARD, 100, false, holdings)
        val lines = FundSources.fcLines(listOf(fund)).split('|').filter { ";HOLDING;" in it }
        assertEquals(400, lines.size)
        assertEquals(100.0, lines.sumOf { it.substringAfterLast(';').toDouble() }, 1e-6)
    }

    /** A cache of the build that kept 50 is fetched again at once, not in a month; a failed try waits for the next day. */
    @Test
    fun aCutCompositionIsDueAtOnce() {
        val cut = FundSources.Fund(
            "IE00BK5BQT80", FundSources.Issuer.VANGUARD, fetchedDay = 100, lastTryDay = 100, countries = mapOf("US" to 60.0),
            top = (1..50).map { FundSources.Top("k$it", "n$it", 1.0) },
        )
        assertTrue(FundHoldings.isDue(cut, 100))
        assertFalse(FundHoldings.isDue(cut.copy(failures = 1), 100))
        val whole = FundSources.summarize("IE00BK5BQT80", FundSources.Issuer.VANGUARD, 100, false, listOf(FundSources.Holding("US1", "A", 100.0, "US", null)))
        assertFalse(FundHoldings.isDue(whole.copy(lastTryDay = 100), 100))
    }
}
