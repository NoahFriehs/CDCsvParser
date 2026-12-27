package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.display.ProfitTrend
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.depotExcessEur
import at.msd.friehs_bicha.cdcsvparser.ui.display.depotRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.parseDepotHoldings
import at.msd.friehs_bicha.cdcsvparser.ui.display.placesOf
import kotlin.test.Test
import kotlin.test.assertEquals

/** Holdings by place: each place's share of a position, the closed ones last. */
class DepotRowsTest {

    private fun wallet(id: Int, currency: String, amount: Double, value: Double, unpriced: Boolean = false, bank: Boolean = false, outside: Boolean = false) =
        WalletRow(
            walletId = id, name = if (bank) "Giro" else currency, currencyType = currency, isFiatBuffer = false, amountText = "", assetValueText = "",
            percentText = null, trend = ProfitTrend.NEUTRAL, transactionCount = 1, amountValue = amount, assetValue = value, percentProfit = null,
            isOutside = outside, isCard = bank, isBank = bank, part = if (bank) WalletPart.CASH else WalletPart.CRYPTO, unpriced = unpriced,
        )

    private val holdings = parseDepotHoldings(
        listOf(
            "DEP;kraken;BTC;0.3;4;2025-01-02;2025-02-03",
            "DEP;Cold;BTC;0.1;1;2025-01-02;2025-02-03",
            "DEP;Binance;FUN;-75;9;2023-01-02;2023-02-03",
            "DEP;kraken;FUN;80;1;2023-01-02;2023-02-03",
            "DEP;Cold;AI;5;1;2023-01-02;2023-02-03",
            "DEP;Cold;SOL;0;2;2023-01-02;2023-02-03",
            "DEP;kraken;X;1;1;2023-01-02;2023-02-03",
            "DEP;Cold;X;-1;1;2023-01-02;2023-02-03",
            "DEP;broken",
        ),
    )
    private val wallets = listOf(
        wallet(1, "BTC", 0.4, 40_000.0), wallet(2, "FUN", 5.0, 0.5), wallet(3, "AI", 5.0, 0.0, unpriced = true), wallet(4, "SOL", 0.0, 0.0),
        wallet(5, "X", 0.0, 0.0), wallet(6, "BTC", -9.0, -900_000.0, outside = true), wallet(7, "EUR", 500.0, 500.0, bank = true),
    )
    private val rows = depotRows(holdings, wallets) { if (it == "X") 2.0 else 0.0 }

    @Test
    fun eachPlaceIsWorthItsShareOfThePosition() {
        assertEquals(listOf("kraken", "Cold", "Giro", "Binance"), rows.map { it.depot })
        // 0.3 of 0.4 BTC, 80 FUN at 0.1, and an X whose two places cancel out: priced by itself.
        assertEquals(30_000.0 + 8.0 + 2.0, rows[0].valueEur, 1e-6)
        assertEquals(10_000.0, rows[1].valueEur, 1e-6)
        assertEquals(500.0, rows[2].valueEur, 1e-6)
        assertEquals(1, rows[1].positions.first { it.currency == "BTC" }.walletId)
    }

    @Test
    fun whatIsMissingIsNamedAndCountsNothing() {
        val cold = rows[1]
        assertEquals(1, cold.unpriced)
        assertEquals(listOf("X"), cold.positions.filter { it.incomplete }.map { it.currency })
        assertEquals(false, cold.positions.any { it.currency == "SOL" })
        // Only leftovers below zero: nothing is held there.
        assertEquals(listOf("Binance"), rows.filter { it.closed }.map { it.depot })
        assertEquals(0.0, rows.last().valueEur, 1e-9)
    }

    @Test
    fun thePlacesLessTheExcessAreThePositions() {
        // 75 FUN at 0.1 below zero at Binance, 1 X at 2.0 below zero in the cold wallet.
        assertEquals(7.5 + 2.0, depotExcessEur(rows), 1e-6)
        val held = wallets.filter { !it.isOutside }.sumOf { it.assetValue }
        assertEquals(held, rows.sumOf { it.valueEur } - depotExcessEur(rows), 1e-6)
    }

    @Test
    fun aPositionKnowsItsPlaces() {
        assertEquals(listOf("kraken", "Cold"), placesOf("BTC", holdings).map { it.depot })
        assertEquals(emptyList(), placesOf("SOL", holdings))
    }
}
