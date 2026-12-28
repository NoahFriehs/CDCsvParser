package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines
import at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines.Dimension
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The core's look-through lines and the manual split the editor writes. */
class LookThroughLinesTest {

    @Test
    fun parsesSlicesPositionsAndTotal() {
        val d = LookThroughLines.parse(
            listOf(
                "LT;US;800;38.1",
                "LT;CRYPTO;300;14.3",
                "LF;LU1681043599;500;MANUAL",
                "LF;IE00B4L5Y983;1000;FETCHED",
                "LF;X;1;WHAT",
                "LTOT;2100",
            ),
        )
        assertEquals(listOf("US", "CRYPTO"), d.slices.map { it.key })
        assertEquals(38.1, d.slices[0].percent, 0.0)
        // The largest position first.
        assertEquals(listOf("IE00B4L5Y983", "LU1681043599"), d.positions.map { it.isin })
        assertEquals(LookThroughLines.Source.MANUAL, d.positions[1].source)
        assertEquals(2100.0, d.totalEur, 0.0)
    }

    @Test
    fun splitTextIsReadForEachDimension() {
        assertEquals(listOf("US" to 60.0, "DE" to 40.0), LookThroughLines.parseSplit("us 60, DE=40", Dimension.COUNTRY))
        assertEquals(
            listOf("NORTH_AMERICA" to 65.5, "EUROPE" to 15.0),
            LookThroughLines.parseSplit("North America 65,5 %; Europe: 15", Dimension.REGION),
        )
        assertEquals(
            listOf("Information Technology" to 25.0),
            LookThroughLines.parseSplit("Information Technology 25", Dimension.SECTOR),
        )
        assertNull(LookThroughLines.parseSplit("US 60, US 10", Dimension.COUNTRY))      // twice
        assertNull(LookThroughLines.parseSplit("US 70, DE 40", Dimension.COUNTRY))      // above 100
        assertNull(LookThroughLines.parseSplit("USA 60", Dimension.COUNTRY))            // not a code
        assertNull(LookThroughLines.parseSplit("Atlantis 10", Dimension.REGION))
        assertNull(LookThroughLines.parseSplit("US 0", Dimension.COUNTRY))
        assertNull(LookThroughLines.parseSplit("", Dimension.COUNTRY))
    }

    @Test
    fun sheetLineRoundTrip() {
        val line = LookThroughLines.splitLine("LU1829220216", Dimension.COUNTRY, listOf("US" to 64.0, "JP" to 5.5))
        assertEquals("FS;LU1829220216-COUNTRY;LU1829220216;COUNTRY;US=64|JP=5.5", line)
        val splits = LookThroughLines.splits(listOf(line, "QW;x;2025;1"))
        assertEquals(listOf("US" to 64.0, "JP" to 5.5), splits["LU1829220216" to Dimension.COUNTRY])
        assertEquals("US 64, JP 5.5", LookThroughLines.splitText(splits.values.first()))
    }

    @Test
    fun scaledFundsAndUnpricedWalletsAreRead() {
        val data = LookThroughLines.parse(
            listOf("LT;CRYPTO;300;100", "LS;IE00B4L5Y983;120", "LU;VVS", "LU;", "LS;bad", "LTOT;300"),
        )
        assertEquals(mapOf("IE00B4L5Y983" to 120.0), data.scaled)
        assertEquals(listOf("VVS"), data.unpriced)
        assertEquals(300.0, data.totalEur, 1e-9)
    }

    @Test
    fun regionsAreReadByTheNamesTheAppShows() {
        val german = mapOf("Nordamerika" to "NORTH_AMERICA", "Naher Osten und Afrika" to "MIDDLE_EAST_AFRICA", "Asien-Pazifik" to "ASIA_PACIFIC")
        assertEquals(
            listOf("NORTH_AMERICA" to 65.0, "MIDDLE_EAST_AFRICA" to 5.0, "ASIA_PACIFIC" to 10.0, "EUROPE" to 15.0),
            LookThroughLines.parseSplit("nordamerika 65, Naher Osten und Afrika 5, Asien-Pazifik 10, Europe 15", Dimension.REGION, german),
        )
    }

    @Test
    fun aSectorIsOneSliceHoweverItIsTyped() {
        assertEquals(
            listOf("Financials" to 15.0, "Information Technology" to 20.0, "OTHER" to 5.0, "My own" to 1.0),
            LookThroughLines.parseSplit("financials 15, INFORMATION TECHNOLOGY 20, Other 5, My own 1", Dimension.SECTOR),
        )
        assertNull(LookThroughLines.parseSplit("Energy 5, energy 5", Dimension.SECTOR))
    }

    @Test
    fun anAcceptedSplitIsWrittenAsTyped() {
        // Rounded to two decimals seven of these add up to over 100.
        val weights = LookThroughLines.parseSplit((1..7).joinToString(", ") { "S$it: 14.285" }, Dimension.SECTOR)!!
        val written = LookThroughLines.splits(listOf(LookThroughLines.splitLine("LU1829220216", Dimension.SECTOR, weights))).values.single()
        assertEquals(weights, written)
        assertEquals("S1 14.285", LookThroughLines.splitText(written.take(1)))
    }

    /** Countries typed, then sectors: Save stores both, not only the one in view. */
    @Test
    fun theEditorStoresEveryDimensionThatWasTyped() {
        val country = LookThroughLines.Dimension.COUNTRY
        val sector = LookThroughLines.Dimension.SECTOR
        fun save(typed: Map<LookThroughLines.Dimension, String>, text: String, stored: Set<LookThroughLines.Dimension> = emptySet()) =
            LookThroughLines.splitsToSave(typed, sector, text, stored, emptyMap())
        val both = save(mapOf(country to "US 65, JP 6", sector to "Energy 20"), "Energy 20")
        assertEquals(setOf(country, sector), both.splits.map { it.first }.toSet())
        // One that cannot be read stops all: the editor shows it.
        val bad = save(mapOf(country to "nonsense", sector to "Energy 20"), "Energy 20")
        assertEquals(country to emptyList(), bad.invalid to bad.splits)
        // Typed and erased again: nothing to store, unless a stored split stands there.
        assertEquals(listOf(sector), save(mapOf(country to " "), "Energy 20").splits.map { it.first })
        assertEquals(country, save(mapOf(country to " "), "Energy 20", setOf(country)).invalid)
        assertEquals(sector, save(emptyMap(), "").invalid)
    }
}
