package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.sync.KrakenApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kraken's private API: the signature and the replies rendered as its CSV exports. */
class KrakenApiTest {

    @Test
    fun signatureMatchesKrakensDocumentedExample() {
        assertEquals(
            "4/dpxb3iT4tp/ZCVEwSnEsLxx0bqyhLpdfOpc6fn7OR8+UClSV5n9E6aSS8MPtnRfp32bAb0nmbRn6H8ndwLUQ==",
            KrakenApi.sign(
                "/0/private/AddOrder",
                "1616492376594",
                "nonce=1616492376594&ordertype=limit&pair=XBTUSD&price=37500&type=buy&volume=1.25",
                "kQH5HW/8p1uGOVjbgWA7FunAmGO8lsSUXNsu3eow76sz84Q18fWxnyRzBHCd3pd5nE9qa99HAZtuZuj6F1huXg==",
            ),
        )
    }

    @Test
    fun bodyPagesFromTheCursor() {
        assertEquals("nonce=1&start=1700000000&ofs=50&ledgers=true", KrakenApi.body("1", 1_700_000_000, 50, true))
        assertEquals("nonce=1&ofs=0", KrakenApi.body("1", null, 0, false))
    }

    @Test
    fun apiTradeRendersToTheExportsLine() {
        // T001 of the core's kraken_trades.csv fixture, as TradesHistory returns it.
        val reply = """
            {"error":[],"result":{"trades":{
              "T002":{"ordertxid":"O002","pair":"XXBTZEUR","time":1709377200.0,"type":"sell","ordertype":"limit",
                      "price":"71000.0","cost":"21.0","fee":"0.05","vol":"0.0003","margin":"0.0","misc":"initiated","ledgers":["L2"]},
              "T001":{"ordertxid":"O001","pair":"XXBTZEUR","time":1709287200.1234,"type":"buy","ordertype":"limit",
                      "price":"70000.0","cost":"49.5","fee":"0.15","vol":"0.0007","margin":"0.0","misc":"initiated","ledgers":["L1"]}
            },"count":2}}
        """.trimIndent()
        val page = (KrakenApi.parseTrades(reply) as KrakenApi.Reply.Ok).page
        assertEquals(2, page.count)
        assertEquals("T002", page.rows[0].second.substringBefore(',').trim('"'))   // newest first
        assertEquals(
            "\"T001\",\"O001\",\"XXBTZEUR\",\"2024-03-01 10:00:00.1234\",\"buy\",\"limit\",70000.0,49.5,0.15,0.0007,0.0,\"initiated\",\"L1\"",
            page.rows[1].second,
        )
        assertTrue(KrakenApi.TRADES_HEADER.startsWith("\"txid\",\"ordertxid\""))
    }

    @Test
    fun ledgerRowsRender() {
        val reply = """
            {"error":[],"result":{"ledger":{
              "L3":{"refid":"S1","time":1709600400,"type":"staking","subtype":"","aclass":"currency","asset":"DOT.S",
                    "amount":"0.25","fee":"0","balance":"0.25"}
            },"count":1}}
        """.trimIndent()
        val page = (KrakenApi.parseLedger(reply) as KrakenApi.Reply.Ok).page
        assertEquals(
            "\"L3\",\"S1\",\"2024-03-05 01:00:00.0000\",\"staking\",\"\",\"currency\",\"DOT.S\",0.25,0,0.25",
            page.rows.single().second,
        )
    }

    @Test
    fun errorsAreClassified() {
        val rate = KrakenApi.parseTrades("""{"error":["EAPI:Rate limit exceeded"]}""") as KrakenApi.Reply.Error
        assertTrue(rate.rateLimited)
        val key = KrakenApi.parseTrades("""{"error":["EAPI:Invalid key"]}""") as KrakenApi.Reply.Error
        assertTrue(key.badKey)
        assertTrue(KrakenApi.parseTrades("<html>") is KrakenApi.Reply.Error)
    }
}
