package at.msd.friehs_bicha.cdcsvparser.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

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
        assertEquals(LocalDateTime.of(2026, 11, 30, 14, 5), parsed.time)
        assertNull(parsed.note)
        assertEquals(line, ManualTxLine.buildLine(parsed))
        assertNull(ManualTxLine.parse("T;m1;2026-11-30T14:05:00;SWAP;BTC;1;1;-"))
        assertNull(ManualTxLine.parse("S;m1;BTC;-;1;-;-"))
    }
}
