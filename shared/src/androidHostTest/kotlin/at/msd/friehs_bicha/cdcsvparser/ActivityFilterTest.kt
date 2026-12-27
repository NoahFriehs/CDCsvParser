package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_deposit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_purchase
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityFilter
import at.msd.friehs_bicha.cdcsvparser.ui.display.OTHER_KIND
import at.msd.friehs_bicha.cdcsvparser.ui.display.RowSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.SOURCE_TAGS
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionIcon
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.rowSourceOf
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceOfDepot
import java.io.File
import org.jetbrains.compose.resources.StringResource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Activity filter kernel: any-of per chip, and across chips, sources by hash prefix. */
class ActivityFilterTest {

    private fun row(id: Int, currency: String, kind: StringResource?, source: RowSource, description: String = "") = TransactionRow(
        id = id,
        date = "",
        monthKey = "",
        description = description,
        currency = currency,
        nativeAmount = "",
        nativeSigned = 0.0,
        assetAmount = "",
        icon = TransactionIcon.OTHER,
        kindLabel = kind,
        source = source,
    )

    private val rows = listOf(
        row(1, "ETH", Res.string.tx_kind_crypto_deposit, RowSource.EXCHANGE, "Persist Wallet"),
        row(2, "BTC", Res.string.tx_kind_crypto_purchase, RowSource.EXCHANGE),
        row(3, "EUR", null, RowSource.CARD, "Bakery"),
        row(4, "BTC", Res.string.tx_kind_crypto_purchase, RowSource.MANUAL),
    )

    private fun ids(filter: ActivityFilter) = rows.filter(filter::matches).map { it.id }

    @Test
    fun emptyFilterKeepsEveryRow() {
        assertEquals(listOf(1, 2, 3, 4), ids(ActivityFilter()))
        assertFalse(ActivityFilter(query = "x").active)
    }

    @Test
    fun setsAreAnyOfAndChipsCombine() {
        assertEquals(listOf(1, 2, 4), ids(ActivityFilter(assets = setOf("ETH", "BTC"))))
        assertEquals(listOf(2, 4), ids(ActivityFilter(assets = setOf("BTC"), kinds = setOf(Res.string.tx_kind_crypto_purchase))))
        assertEquals(listOf(3), ids(ActivityFilter(kinds = setOf(OTHER_KIND))))
        assertEquals(listOf(4), ids(ActivityFilter(assets = setOf("BTC"), manualOnly = true)))
        assertEquals(listOf(3), ids(ActivityFilter(depots = setOf("card"))))
        assertEquals(listOf(1), ids(ActivityFilter(query = "persist")))
        assertTrue(ActivityFilter(manualOnly = true).active)
    }

    @Test
    fun optionsListOnlyWhatOccurs() {
        val options = ActivityFilter.options(rows)
        assertEquals(listOf("ETH", "BTC", "EUR"), options.assets)
        // "Other" goes last.
        assertEquals(listOf(Res.string.tx_kind_crypto_deposit, Res.string.tx_kind_crypto_purchase, OTHER_KIND), options.kinds)
        assertEquals(listOf("exchange", "card", "manual"), options.depots)
        assertTrue(options.hasManual)
    }

    @Test
    fun sourceComesFromTheHashPrefix() {
        assertEquals(RowSource.MANUAL, rowSourceOf("manual:abc", false))
        assertEquals(RowSource.MAPPED, rowSourceOf("mpd:x", false))
        assertEquals(RowSource.TRADE_REPUBLIC, rowSourceOf("trs:", false))
        assertEquals(RowSource.KRAKEN, rowSourceOf("krl:1", false))
        assertEquals(RowSource.BITPANDA, rowSourceOf("bpa:1", false))
        assertEquals(RowSource.FLATEX, rowSourceOf("flx:9", false))
        assertEquals(RowSource.EXCHANGE, rowSourceOf("0xabc", false))
        assertEquals(RowSource.EXCHANGE, rowSourceOf(null, false))
        assertEquals(RowSource.CARD, rowSourceOf("whatever", true))
        // A bank account's rows live in the card ledger but are no card rows.
        assertEquals(RowSource.BANK, rowSourceOf("mp:stmk-umsaetze:DEPOSIT:1", true, "bank"))
        // ... also after the core's row XML became a card Transaction.
        val data = at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData(transactionId = 1).apply {
            transHash = "mp:stmk-umsaetze:DEPOSIT:1"
            source = "bank"
        }
        val card = at.msd.friehs_bicha.cdcsvparser.transactions.Transaction.fromData(data, isCard = true)
        assertEquals(RowSource.BANK, rowSourceOf(card.transHash, card.isCard, card.source))
    }

    @Test
    fun theCoresSourceTagTellsCdcFromBlockPit() {
        assertEquals(RowSource.CDC, rowSourceOf("", false, "cdc"))
        assertEquals(RowSource.BLOCKPIT, rowSourceOf("t3", false, "blockpit"))
        assertEquals(RowSource.KRAKEN, rowSourceOf(null, false, "kraken"))
        assertEquals(RowSource.BITPANDA, rowSourceOf(null, false, "bitpanda"))
        assertEquals(RowSource.TRADE_REPUBLIC, rowSourceOf("trs:1", false, "tr"))
        // A card row stays a card row; without a tag the hash rules apply.
        assertEquals(RowSource.CARD, rowSourceOf("", true, "card"))
        assertEquals(RowSource.MANUAL, rowSourceOf("manual:a", false))
        assertEquals(RowSource.EXCHANGE, rowSourceOf("", false))
    }

    @Test
    fun aValueNoRowOffersAnyMoreIsDropped() {
        // The only manual row is gone: the Manual chip and the MANUAL source must not keep the list empty.
        val left = rows.filterNot { it.source == RowSource.MANUAL }
        val stale = ActivityFilter(assets = setOf("BTC", "DOGE"), depots = setOf("manual"), manualOnly = true)
        val within = stale.within(ActivityFilter.options(left))
        assertEquals(setOf("BTC"), within.assets)
        assertEquals(emptySet<String>(), within.depots)
        assertFalse(within.manualOnly)
        assertEquals(listOf(2), left.filter { within.matches(it) }.map { it.id })
        // Values that still occur stay as chosen.
        val fine = ActivityFilter(query = "x", kinds = setOf(OTHER_KIND), manualOnly = true)
        assertEquals(fine, fine.within(ActivityFilter.options(rows)))
    }

    @Test
    fun everyCoreSourceTagHasItsSource() {
        val header = File("../app/src/main/cpp/RowSource.h").readText()
        val tags = Regex("""inline const char \*const k\w+ = "(\w+)";""").findAll(header).map { it.groupValues[1] }.toSet()
        assertTrue("no tags read from RowSource.h", tags.size >= 9)
        assertEquals(tags, SOURCE_TAGS.keys)
        // A tag the app does not know shows as its own source, not as an exchange row.
        assertEquals(RowSource.OTHER, rowSourceOf("", false, "newbroker"))
    }

    @Test
    fun theDepotFilterTellsTheExchangesOfOneExportApart() {
        val list = listOf(
            row(1, "BTC", null, RowSource.BLOCKPIT).copy(depot = "Binance"),
            row(2, "BTC", null, RowSource.BLOCKPIT).copy(depot = "kraken"),
            row(3, "BTC", null, RowSource.KRAKEN),
        )
        // The Kraken file and Kraken inside the BlockPit file are one place, the largest first.
        assertEquals(listOf("kraken", "Binance"), ActivityFilter.options(list).depots)
        assertEquals(listOf(2, 3), list.filter { ActivityFilter(depots = setOf("kraken")).matches(it) }.map { it.id })
        assertEquals(RowSource.EXCHANGE, sourceOfDepot("exchange"))
        assertEquals(RowSource.MAPPED, sourceOfDepot("mapped:scalable"))
        assertEquals(null, sourceOfDepot("Binance"))
    }
}
