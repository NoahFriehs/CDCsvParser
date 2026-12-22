package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder.Holding
import kotlin.test.Test
import kotlin.test.assertEquals

class ChipOrderTest {

    @Test
    fun valueDescendingWithSymbolTieBreak() {
        val values = mapOf("ADA" to 10.0, "BTC" to 500.0, "ETH" to 10.0)
        assertEquals(listOf("BTC", "ADA", "ETH"), ChipOrder.order(listOf("ETH", "ADA", "BTC"), values, 12))
    }

    @Test
    fun unpricedSymbolsFollowAlphabetically() {
        val values = mapOf("ETH" to 1.0)
        assertEquals(listOf("ETH", "AAA", "ZZZ"), ChipOrder.order(listOf("ZZZ", "ETH", "AAA"), values, 12))
    }

    @Test
    fun capKeepsTheMostValuable() {
        val currencies = (1..15).map { "S${it.toString().padStart(2, '0')}" }
        val values = currencies.associateWith { it.drop(1).toDouble() }
        assertEquals(listOf("S15", "S14", "S13"), ChipOrder.order(currencies, values, 3))
    }

    @Test
    fun valuesSumAcrossWalletsAndSkipUnknownPrices() {
        val holdings = listOf(
            Holding("BTC", 0.5), Holding("BTC", 0.25),
            Holding("NOPE", 100.0),
            Holding("EUR", 42.0, eurDenominated = true),
        )
        val values = ChipOrder.valueBySymbol(holdings, mapOf("BTC" to 100.0))
        assertEquals(mapOf("BTC" to 75.0, "EUR" to 42.0), values)
    }

    @Test
    fun fiatRanksByItsLastKnownRate() {
        val holdings = listOf(Holding("USD", 100.0), Holding("ETH", 0.01))
        val values = ChipOrder.valueBySymbol(holdings, mapOf("USD" to 0.9, "ETH" to 3000.0))
        assertEquals(listOf("USD", "ETH"), ChipOrder.order(listOf("ETH", "USD"), values, 12))
    }

    @Test
    fun duplicateCurrenciesCollapse() {
        assertEquals(listOf("A"), ChipOrder.order(listOf("A", "A"), emptyMap(), 12))
    }
}
