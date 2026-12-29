package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.InstrumentKind.COIN
import at.msd.friehs_bicha.cdcsvparser.app.InstrumentKind.STOCK
import at.msd.friehs_bicha.cdcsvparser.price.PriceApi.CoinGeckoSearchCoin
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.typedInstrument
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.InstrumentInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class InstrumentSearchTest {

    private val sui = Instrument("SUI", COIN, "Sui")
    private val sun = Instrument("SUI", STOCK, "Sun Communities, Inc.", "NYSE")

    /** The price sources know one coin per ticker: another of the same letters would show that one's price. */
    @Test
    fun onlyTheCoinTheAppPricesIsOffered() {
        val hits = InstrumentSearch.coins(
            listOf(
                CoinGeckoSearchCoin("suitcase", "SUI", "Suitcase"), CoinGeckoSearchCoin("sui", "sui", "Sui"),
                CoinGeckoSearchCoin("newcoin", "NEWC", "New Coin"), CoinGeckoSearchCoin("newcat", "NEWC", "New Cat"),
                CoinGeckoSearchCoin("fake-btc", "BTC", "Bitcoin 2"), CoinGeckoSearchCoin("odd", "${'$'}ODD!", "Odd"),
            ),
        )
        assertEquals(listOf(sui, Instrument("NEWC", COIN, "New Coin")), hits)
    }

    /** One pause for all of the app's CoinGecko calls: a search neither asks during it nor keeps a 429 to itself. */
    @Test
    fun theCoinSearchSharesThePriceSourcesPause() {
        var calls = 0
        val api = object : PriceApi.CoinGeckoApi by PriceApi.coinGecko {
            override fun search(query: String): ApiCall<PriceApi.CoinGeckoSearchResponse> {
                calls++
                return ApiCall { ApiResponse.error(429, "{}") }
            }
        }
        val before = AssetValue.getInstance().priceProvider
        val prices = CryptoPricesCryptoCompare(cgApi = api)
        AssetValue.getInstance().priceProvider = prices
        try {
            assertEquals(null, InstrumentSearch.searchCoins("sui"))
            assertEquals(1, calls)
            assertEquals(true, prices.isCoinGeckoInCooldown())
            assertEquals(null, InstrumentSearch.searchCoins("sui"))
            assertEquals(1, calls)
        } finally {
            AssetValue.getInstance().priceProvider = before
        }
    }

    @Test
    fun aSecurityComesWithItsNameAndVenue() {
        val reply = """{"quotes":[{"symbol":"SUI","quoteType":"EQUITY","longname":"Sun Communities, Inc.","exchDisp":"NYSE"},
            {"symbol":"SUI20947-USD","quoteType":"CRYPTOCURRENCY","shortname":"Sui USD"},
            {"symbol":"^GSPC","quoteType":"INDEX","shortname":"S&P 500"},{"quoteType":"EQUITY"},7]}"""
        assertEquals(listOf(sun, Instrument("^GSPC", STOCK, "S&P 500")), InstrumentSearch.securities(Json.parseToJsonElement(reply)))
        assertEquals(emptyList(), InstrumentSearch.securities(Json.parseToJsonElement("[]")))
    }

    @Test
    fun aTypedTickerIsTheCoinTheAppKnowsOrTheOnlyMatchOrTheUsersChoice() {
        val coin = { _: String -> true }
        val noCoin = { _: String -> false }
        assertEquals(sui, typedInstrument("SUI", listOf(sui, sun), coin))
        assertEquals(Instrument("SUI", COIN), typedInstrument("SUI", emptyList(), coin))
        assertEquals(sun, typedInstrument("SUI", listOf(sun), noCoin))
        assertEquals(null, typedInstrument("SUI", listOf(sui, sun), noCoin))
        // Offline: as typed, guessed as before.
        assertEquals(Instrument("SUI"), typedInstrument("SUI", emptyList(), noCoin))
    }

    @Test
    fun typingDropsThePickAndSaveNamesTheProblem() {
        val input = InstrumentInput(null) { symbol, hits -> typedInstrument(symbol, hits) { false } }
        assertEquals(null, input.take())
        assertEquals(InstrumentInput.Problem.INVALID, input.problem)
        input.type("sui")
        input.hits = listOf(sui, sun)
        assertEquals(null, input.take())
        assertEquals(InstrumentInput.Problem.AMBIGUOUS, input.problem)
        input.pick(sun)
        assertEquals(sun, input.take())
        assertEquals(null, input.problem)
        input.type("SUIX")
        input.hits = emptyList()
        assertEquals(Instrument("SUIX"), input.take())
    }
}
