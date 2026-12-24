package at.msd.friehs_bicha.cdcsvparser.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlinx.datetime.LocalDateTime

class ManualTxLineTest {

    private fun build(
        type: ManualTxLine.Type = ManualTxLine.Type.BUY,
        time: String = "2026-11-30 14:05",
        symbol: String = "btc",
        amount: String = "0,5",
        eur: String = "40000",
        note: String = "",
    ) = ManualTxLine.build("m1", type, time, symbol, amount, eur, note)

    @Test
    fun buildsTheCoreLine() {
        assertEquals("T;m1;2026-11-30T14:05:00;BUY;BTC;0.5;40000;-", build())
        assertEquals(
            "T;m1;2026-11-30T14:05:00;REWARD;ETH;0.1;20;staking;; weekly",
            build(ManualTxLine.Type.REWARD, symbol = "ETH", amount = "0.1", eur = "20", note = "staking; weekly"),
        )
    }

    @Test
    fun spendUsesTheMerchantAndTheEurAmount() {
        // The amount field is ignored for a payment; the merchant keeps its case.
        assertEquals(
            "T;m1;2026-11-30T14:05:00;SPEND;Corner Café;12.5;12.5;-",
            build(ManualTxLine.Type.SPEND, symbol = " Corner Café ", amount = "", eur = "12,50"),
        )
        assertNull(build(ManualTxLine.Type.SPEND, symbol = "Shop", eur = "0"))
        assertNull(build(ManualTxLine.Type.SPEND, symbol = " ", eur = "5"))
    }

    @Test
    fun rejectsBadInput() {
        assertNull(build(time = "2026-02-30 10:00"))
        assertNull(build(time = "30.11.2026 10:00"))
        assertNull(build(symbol = "BT-C"))
        assertNull(build(amount = "0"))
        assertNull(build(amount = "x"))
        assertNull(build(eur = "-1"))
        assertNotNull(build(eur = "0"))   // a transfer or a gift may carry no value
    }

    @Test
    fun parseRoundTrips() {
        val line = build(ManualTxLine.Type.SPEND, symbol = "A;B", eur = "3")!!
        val parsed = ManualTxLine.parse(line)!!
        assertEquals("A;B", parsed.symbol)
        assertEquals(ManualTxLine.Type.SPEND, parsed.type)
        assertEquals(LocalDateTime(2026, 11, 30, 14, 5), parsed.time)
        assertNull(parsed.note)
        assertEquals(line, ManualTxLine.buildLine(parsed))
        assertNull(ManualTxLine.parse("T;m1;2026-11-30T14:05:00;SWAP;BTC;1;1;-"))
        assertNull(ManualTxLine.parse("S;m1;BTC;-;1;-;-"))
    }

    @Test
    fun isinNeedsItsCheckDigit() {
        assertTrue(ManualTxLine.isIsin("IE00B4L5Y983"))
        assertTrue(ManualTxLine.isIsin("US0378331005"))
        assertTrue(ManualTxLine.isIsin("LU0908500753"))
        assertFalse(ManualTxLine.isIsin("IE00B4L5Y984"))
        assertFalse(ManualTxLine.isIsin("BTC"))
        assertFalse(ManualTxLine.isIsin("ie00b4l5y983"))
    }

    @Test
    fun stockTradeIsABuyOrSellOfTheIsinAtQuantityTimesPrice() {
        val buy = ManualTxLine.buildStock("s1", false, "2025-03-04 10:00", " ie00b4l5y983 ", "2,5", "100.4", "")
        assertEquals("T;s1;2025-03-04T10:00:00;BUY;IE00B4L5Y983;2.5;251;-", buy)
        val parsed = ManualTxLine.parse(buy!!)!!
        assertTrue(parsed.isStock)
        assertEquals(100.4, parsed.pricePerShare, 1e-9)

        val sell = ManualTxLine.buildStock("s2", true, "2025-04-01 09:30", "US0378331005", "1", "180", "Apple")
        assertEquals("T;s2;2025-04-01T09:30:00;SELL;US0378331005;1;180;Apple", sell)

        assertNull(ManualTxLine.buildStock("s3", false, "2025-03-04 10:00", "IE00B4L5Y984", "1", "1", ""))
        assertNull(ManualTxLine.buildStock("s3", false, "2025-03-04 10:00", "IE00B4L5Y983", "0", "1", ""))
        assertNull(ManualTxLine.buildStock("s3", false, "2025-03-04 10:00", "IE00B4L5Y983", "1", "-1", ""))
        assertNull(ManualTxLine.buildStock("s3", false, "2025-03-04", "IE00B4L5Y983", "1", "1", ""))
        assertFalse(ManualTxLine.parse("T;m1;2026-11-30T14:05:00;BUY;BTC;1;1;-")!!.isStock)
    }

    @Test
    fun fractionalStockTradeKeepsItsQuantityInGerman() {
        // "2.125" would read back as 2125 shares in a German locale.
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val buy = ManualTxLine.buildStock("s1", false, "2025-03-04 10:00", "IE00B4L5Y983", "2,125", "1", "")
            assertEquals("T;s1;2025-03-04T10:00:00;BUY;IE00B4L5Y983;2.125;2.125;-", buy)
        } finally {
            Locale.setDefault(before)
        }
    }

    /** Cards would count it at once while the charts end today. */
    @Test
    fun aDayInTheFutureIsRefused() {
        val today = java.time.LocalDate.now()
        assertNull(build(time = "${today.plusDays(1)} 00:00"))
        assertNotNull(build(time = "$today 23:59"))
    }
}
