package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.core.CoreCodec.Companion.RS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The verb table and the framing of [CoreCodec] over a recording fake of the native entry. */
class CoreCodecTest {

    private class FakeNative(var answer: String? = "OK") : CoreNative {
        val calls = mutableListOf<Pair<String, String>>()
        var priced: String? = null

        override fun call(verb: String, payload: ByteArray): ByteArray? {
            calls += verb to payload.decodeToString()
            return answer?.encodeToByteArray()
        }

        override fun staticPrice(symbol: String): Double {
            priced = symbol
            return 42.5
        }
    }

    private val native = FakeNative()
    private val logged = mutableListOf<String>()
    private val codec = CoreCodec(native) { logged += it }

    private fun sent(): Pair<String, String> = native.calls.single()

    private fun rs(vararg parts: String) = parts.joinToString(RS.toString())

    private fun list(vararg items: String) = rs("L", items.size.toString(), *items)

    @Test
    fun everyVerbSendsItsNameAndPayload() {
        val cases: List<Pair<() -> Any?, Pair<String, String>>> = listOf(
            { codec.init("log", "save/") } to ("INIT" to rs("log", "save/")),
            { codec.detectMode(listOf("h", "r")) } to ("DETECT_MODE" to rs("2", "h", "r")),
            { codec.failedLines() } to ("GET_FAILED_LINES" to ""),
            { codec.wasLastParseBudgetCut() } to ("WAS_BUDGET_CUT" to ""),
            { codec.lastParseUnprocessedRows() } to ("GET_UNPROCESSED_ROWS" to ""),
            { codec.initWithData(listOf("a", "b"), 3, "log", 120_000L) } to
                ("INIT_WITH_DATA" to rs("3", "120000", "log", "2", "a", "b")),
            { codec.appendWithData(listOf("a"), 4, "log", 5L) } to
                ("APPEND_WITH_DATA" to rs("4", "5", "log", "1", "a")),
            { codec.duplicateSkips() } to ("GET_DUP_SKIPS" to ""),
            { codec.save("/s/") } to ("SAVE" to "/s/"),
            { codec.load("/s/") } to ("LOAD" to "/s/"),
            { codec.modes() } to ("GET_MODES" to ""),
            { codec.setWalletData(listOf("w")) } to ("SET_WALLET_DATA" to rs("1", "w")),
            { codec.setTransactionData(listOf("t", "u")) } to ("SET_TX_DATA" to rs("2", "t", "u")),
            { codec.setCardWalletData(emptyList()) } to ("SET_CARD_WALLET_DATA" to "0"),
            { codec.setCardTransactionData(listOf("")) } to ("SET_CARD_TX_DATA" to rs("1", "")),
            { codec.clearAll() } to ("CLEAR_ALL" to ""),
            { codec.calculateBalances() } to ("CALC_BALANCES" to ""),
            { codec.currencies() } to ("GET_CURRENCIES" to ""),
            { codec.setPrice(listOf(1.5, 0.0)) } to ("SET_PRICE" to "3ff80000000000000000000000000000"),
            { codec.setPrice(listOf(-0.0, Double.NaN, Double.POSITIVE_INFINITY)) } to
                ("SET_PRICE" to "80000000000000007ff80000000000007ff0000000000000"),
            { codec.setPrice(emptyList()) } to ("SET_PRICE" to ""),
            { codec.totalMoneySpent() } to ("GET_TOTAL_SPENT" to ""),
            { codec.totalValueOfAssets() } to ("GET_TOTAL_VALUE" to ""),
            { codec.totalBonus() } to ("GET_TOTAL_BONUS" to ""),
            { codec.totalMoneySpentCard() } to ("GET_TOTAL_SPENT_CARD" to ""),
            { codec.transactions() } to ("GET_TX" to ""),
            { codec.wallets() } to ("GET_WALLETS" to ""),
            { codec.cardTransactions() } to ("GET_CARD_TX" to ""),
            { codec.cardWallets() } to ("GET_CARD_WALLETS" to ""),
            { codec.walletValue(7) } to ("GET_WALLET_VALUE" to "7"),
            { codec.walletBonus(8) } to ("GET_WALLET_BONUS" to "8"),
            { codec.walletSpent(9) } to ("GET_WALLET_SPENT" to "9"),
            { codec.dailySeries() } to ("DAILY_SERIES" to ""),
            { codec.dailyWalletSeries() } to ("DAILY_WALLET_SERIES" to ""),
            { codec.uncostedLegs() } to ("UNCOSTED_LEGS" to ""),
            { codec.subDailySpentSeries(900, 0L) } to ("SUB_DAILY_SPENT" to rs("900", "0")),
            { codec.subDailyWalletSeries(21600, 1_700_000_000L) } to
                ("SUB_DAILY_WALLET" to rs("21600", "1700000000")),
            { codec.query("SPEND;2026-11") } to ("QUERY" to "SPEND;2026-11"),
            { codec.sheetSet("L;id;Car") } to ("SHEET_SET" to "L;id;Car"),
            { codec.sheetDelete("Lid") } to ("SHEET_DELETE" to "Lid"),
            { codec.sheetClear() } to ("SHEET_CLEAR" to ""),
            { codec.sheetList("L") } to ("SHEET_LIST" to "L"),
            { codec.sheetSnapshot() } to ("SHEET_SNAPSHOT" to ""),
            { codec.exportCsv() } to ("EXPORT_CSV" to ""),
            { codec.alertCheck() } to ("ALERT_CHECK" to ""),
            { codec.computeReturns("R;a\nR;b") } to ("COMPUTE_RETURNS" to "R;a\nR;b"),
            { codec.previewMapped(listOf("h", "r"), "MP;x") } to ("PREVIEW_MAPPED" to rs("MP;x", "2", "h", "r")),
            { codec.mappedBuiltins() } to ("MAPPED_BUILTINS" to ""),
        )
        assertEquals(46, cases.map { it.second.first }.toSet().size)
        for ((run, expected) in cases) {
            native.calls.clear()
            run()
            assertEquals(expected, sent())
        }
    }

    @Test
    fun staticPriceGoesStraightToTheNative() {
        assertEquals(42.5, codec.staticPrice("BTC"), 0.0)
        assertEquals("BTC", native.priced)
        assertTrue(native.calls.isEmpty())
    }

    @Test
    fun resultsDecodeToTheirTypes() {
        native.answer = "1"
        assertTrue(codec.init("l", "s"))
        assertTrue(codec.sheetSet("x"))
        native.answer = "0"
        assertFalse(codec.save("s"))
        native.answer = "-1"
        assertEquals(-1, codec.detectMode(emptyList()))
        native.answer = "9000000000"
        assertEquals(9_000_000_000L, codec.duplicateSkips())
        native.answer = "1234.5678901234567"
        assertEquals(1234.5678901234567, codec.totalMoneySpent(), 0.0)
        native.answer = list("a", "", "c;d")
        assertEquals(listOf("a", "", "c;d"), codec.transactions())
        native.answer = list()
        assertEquals(emptyList<String>(), codec.currencies())
        native.answer = list("")
        assertEquals(listOf(""), codec.sheetList("L"))
        native.answer = list("", "")
        assertEquals(listOf("", ""), codec.alertCheck())
    }

    @Test
    fun doublesCrossInTheirExactForms() {
        for ((text, value) in listOf(
            "NaN" to Double.NaN,
            "Infinity" to Double.POSITIVE_INFINITY,
            "-Infinity" to Double.NEGATIVE_INFINITY,
            "-0" to -0.0,
            "1.0000000000000001e-300" to 1e-300,
            "1e+20" to 1e20,
        )) {
            native.answer = text
            assertEquals(value, codec.totalValueOfAssets(), 0.0, text)
        }
        native.answer = "-0"
        assertEquals((-0.0).toRawBits(), codec.totalBonus().toRawBits())
        native.calls.clear()
        codec.setPrice(listOf(Double.NaN, Double.POSITIVE_INFINITY, -0.0, 1e-300))
        assertEquals(
            "7ff80000000000007ff0000000000000800000000000000001a56e1fc2f8f359",
            sent().second,
        )
    }

    @Test
    fun exportAndReturnsKeepNullApartFromEmpty() {
        native.answer = "NULL"
        assertNull(codec.exportCsv())
        native.answer = "S$RS"
        assertEquals("", codec.exportCsv())
        assertEquals("", codec.computeReturns("x"))
        native.answer = "S${RS}a\nb"
        assertEquals("a\nb", codec.computeReturns("x"))
    }

    @Test
    fun failuresAnswerLikeTheOldBridgeAndAreLogged() {
        for (answer in listOf("ERR;EXCEPTION;boom", "ERR;BAD_PAYLOAD", "ERR;UNKNOWN_VERB", null)) {
            native.answer = answer
            logged.clear()
            assertFalse(codec.init("l", "s"))
            assertEquals(-1, codec.detectMode(listOf("h")))
            assertEquals(-1, codec.failedLines())
            assertFalse(codec.wasLastParseBudgetCut())
            assertEquals(0, codec.lastParseUnprocessedRows())
            assertFalse(codec.initWithData(listOf("a"), 1, "l", 0L))
            assertEquals(0L, codec.duplicateSkips())
            assertEquals(0, codec.modes())
            assertEquals(0.0, codec.walletValue(1), 0.0)
            assertNull(codec.transactions())
            assertNull(codec.exportCsv())
            assertNull(codec.computeReturns("x"))
            assertEquals(12, logged.size)
            assertTrue(logged.first().startsWith("INIT"), logged.first())
        }
    }

    @Test
    fun aMalformedListIsNull() {
        for (answer in listOf("OK", "L", "L${RS}x", list("a").replace("${RS}1$RS", "${RS}2$RS"), "1")) {
            native.answer = answer
            assertNull(codec.transactions(), answer)
        }
    }

    @Test
    fun separatorAndNulInsideAFieldBecomeSpaces() {
        codec.initWithData(listOf("a${RS}b", "c\u0000d"), 1, "lo${RS}g", 0L)
        assertEquals(rs("1", "0", "lo g", "2", "a b", "c d"), sent().second)
        native.calls.clear()
        codec.sheetSet("L;x${RS}y\u0000z")
        assertEquals("L;x${RS}y z", sent().second)
    }

    @Test
    fun utf8TextIsPassedThroughUnchanged() {
        val label = "L;id-1;Car 🚗 café;;loan"
        codec.sheetSet(label)
        assertEquals(label, sent().second)
        native.answer = list(label)
        assertEquals(listOf(label), codec.sheetList("L"))
    }
}
