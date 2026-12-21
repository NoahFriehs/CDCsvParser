package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines
import at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines.Dimension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
        assertEquals("FS;LU1829220216-COUNTRY;LU1829220216;COUNTRY;US=64.00|JP=5.50", line)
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
}
