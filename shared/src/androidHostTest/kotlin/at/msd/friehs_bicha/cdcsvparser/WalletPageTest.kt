package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotPart
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionsViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.WalletsViewModel
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.wallet.isRowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A position's page: which rows and which wallet it shows. */
@OptIn(ExperimentalCoroutinesApi::class)
class WalletPageTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private class FakeCore : CoreSource {
        override val isCoreInitialized = false
        override val lastFailedLines = 0
        override val lastDuplicateSkips = 0L
        override val errorCounter = CoreFeed<Int>()
        override val parsedDataFeed = CoreFeed<ParseData>()
        override val chartSeriesFeed = CoreFeed<ChartSeries>()
        override val transactionsFeed = CoreFeed<ArrayList<Transaction>>()
        override val cardTransactionsFeed = CoreFeed<ArrayList<Transaction>>()
        override val walletsFeed = CoreFeed<ArrayList<Wallet>>()
        override val allWalletsFeed = CoreFeed<ArrayList<Wallet>>()
        override val logFilePath = ""
        override fun <T> onCoreThread(block: () -> T): T = block()
        override suspend fun subDailySpentSeries(windowSeconds: Int, fromEpoch: Long) = emptyList<String>()
        override suspend fun subDailyWalletSeries(windowSeconds: Int, fromEpoch: Long) = emptyList<String>()
        override fun getAssetMap(walletId: Int): WalletAssets = throw UnsupportedOperationException()
        override fun importData(data: ArrayList<String>?, mode: Int, fileName: String?) = Unit
        override fun importFile(fileName: String, mode: Int, toCloud: Boolean) = Unit
        override fun importCombined(fileNames: List<String>, mode: Int, toCloud: Boolean) = Unit
        override fun fastStart() = Unit
        override fun loadSavedModel() = Unit
        override fun loadFromCloud() = Unit
        override fun saveToCloud(emptiedByUser: Boolean) = Unit
        override fun refreshPricesIfStale() = Unit

        /** Null = the core has not answered yet. */
        var parts: Map<String, Set<Int>> = emptyMap()
        override suspend fun depotPart(currency: String, depot: String): DepotPart? =
            parts[depot]?.let { DepotPart(currency, depot, it, 1.0, 0.0, 0.0, moved = false) }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val eur = Wallet(1, "EUR", 100.0)
    private val btc = Wallet(2, "BTC", 1.0)
    private val eth = Wallet(3, "ETH", 1.0)
    private val outsideBtc = Wallet(4, "BTC", -1.0, isOutsideWallet = true)
    private val card = Wallet(5, "EUR", 20.0, isCard = true, typeString = "Groceries")

    private fun tx(walletId: Int, currency: String, to: String? = null, isCard: Boolean = false, id: Int = 1) = Transaction(
        transactionId = id, description = "", walletId = walletId, date = null, currencyType = currency, amount = 1.0,
        nativeAmount = 1.0, transactionType = TransactionType.STRING, toCurrency = to, isCard = isCard,
    )

    @Test
    fun aCoinsRowsAreThoseItMovedIn() {
        fun of(tx: Transaction) = listOf(eur, btc, eth, outsideBtc, card).filter { isRowOf(tx, it) }.map { it.walletId }
        // The core lists a row once: a sale under the cash it brought, a buy from cash under the cash too,
        // a swap under the coin that arrived.
        assertEquals("sale to EUR", listOf(1, 2), of(tx(1, "BTC")))
        assertEquals("buy from EUR", listOf(1, 2), of(tx(1, "EUR", to = "BTC")))
        assertEquals("swap BTC to ETH", listOf(2, 3), of(tx(3, "ETH", to = "BTC")))
        assertEquals("deposit", listOf(2), of(tx(2, "BTC")))
        assertEquals("card payment", listOf(5), of(tx(5, "EUR", isCard = true)))
    }

    @Test
    fun theSearchTextStaysWithItsFilter() = runTest(dispatcher) {
        val vm = WalletsViewModel(core = FakeCore(), compute = dispatcher)
        vm.onSearchChanged("eth ")
        assertEquals("eth ", vm.searchText)
    }

    @Test
    fun anOutsideWalletOpensItsOwnPage() = runTest(dispatcher) {
        val core = FakeCore()
        core.allWalletsFeed.post(arrayListOf(eur, btc, eth, outsideBtc))
        core.walletsFeed.post(arrayListOf())
        val vm = WalletsViewModel(core = core, compute = dispatcher)
        val job = backgroundScope.launch { vm.rows.collect {} }
        vm.showPartOf(outsideBtc.walletId)
        assertEquals(1, vm.rows.value.count { it.walletId == outsideBtc.walletId })
        job.cancel()
    }

    @Test
    fun aPageOpenedFromADepotListsOnlyThatDepotsRows() = runTest(dispatcher) {
        val core = FakeCore()
        core.parts = mapOf("kraken" to setOf(1, 3), "Cold" to setOf(2))
        core.allWalletsFeed.post(arrayListOf(eur, btc))
        core.transactionsFeed.post(ArrayList((1..3).map { tx(2, "BTC", id = it) }))
        core.cardTransactionsFeed.post(arrayListOf())
        val vm = TransactionsViewModel(core = core, compute = dispatcher)
        backgroundScope.launch { vm.walletRows.collect {} }
        vm.selectDepot("BTC", "kraken")
        vm.selectWallet(2)
        assertEquals(setOf(1, 3), vm.walletRows.value.map { it.id }.toSet())
        vm.selectDepot("BTC", "Cold")
        assertEquals(setOf(2), vm.walletRows.value.map { it.id }.toSet())
        // A place without an answer lists nothing: never every place's rows under its name.
        vm.selectDepot("BTC", "nowhere")
        assertEquals(0, vm.walletRows.value.size)
        vm.selectDepot("BTC", null)
        assertEquals(3, vm.walletRows.value.size)
    }
}
