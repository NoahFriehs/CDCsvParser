package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import platform.Foundation.NSTemporaryDirectory

/** The C++ core itself through its iOS binding, on an anonymous card export. */
class CoreOnIosTest {

    private val failures = mutableListOf<String>()
    private val codec = CoreCodec(coreNative) { failures += it }
    private val log = NSTemporaryDirectory() + "core-test.log"

    private val card = """
        Timestamp (UTC),Transaction Description,Currency,Amount,To Currency,To Amount,Native Currency,Native Amount,Native Amount (in USD),Transaction Kind,Transaction Hash
        2024-04-01 12:00:00,Supermarket 🛒,VISA,10.00,EUR,-10.00,EUR,-10.00,-11.00,0,
        2024-04-02 08:30:00,Cafeteria,Visa,15.00,EUR,-15.00,EUR,-15.00,-16.50,0,
        2024-04-03 09:00:00,Streaming,Master,5.00,EUR,-5.00,EUR,-5.00,-5.50,0,
        2024-04-04 10:00:00,Groceries,Master,42.00,EUR,-42.00,EUR,-42.00,-46.20,0,
    """.trimIndent().lines()

    @Test
    fun aCardExportParsesAndAnswersQueries() {
        assertEquals(CARD, codec.detectMode(card))
        assertTrue(codec.initWithData(card, CARD, log, parseBudgetMs = 10_000))
        assertEquals(listOf("CARDROWS;4"), codec.query("BANK"))
        assertEquals(listOf("CAT;GROCERIES;52;2", "CAT;DINING;15;1", "CAT;SUBSCRIPTIONS;5;1"), codec.query("SPEND;2024-04"))
        assertEquals(emptyList(), failures)
    }

    @Test
    fun anEmojiCrossesBothWays() {
        assertTrue(codec.initWithData(card, CARD, log, parseBudgetMs = 10_000))
        val rows = codec.cardTransactions().orEmpty()
        assertEquals(4, rows.size)
        assertTrue("<description>Supermarket 🛒</description>" in rows.first(), rows.first())
    }

    @Test
    fun theStaticPriceAndAnUnknownVerbAnswer() {
        assertTrue(codec.staticPrice("BTC") > 0.0)
        assertEquals(0.0, codec.staticPrice("NOPE"))
        assertEquals("ERR;UNKNOWN_VERB", coreNative.call("NO_SUCH", ByteArray(0))?.decodeToString())
    }

    private companion object {
        /** The core's Mode::Card ordinal. */
        const val CARD = 1
    }
}
