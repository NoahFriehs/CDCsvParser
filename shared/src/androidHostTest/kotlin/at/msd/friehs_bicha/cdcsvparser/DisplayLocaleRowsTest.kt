package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.ui.display.DisplayLocale
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.TransactionsViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.WalletsViewModel
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * A per-app language switch recreates the activity but keeps the
 * view-models: their pre-formatted rows must follow the new locale.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DisplayLocaleRowsTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var previous: Locale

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
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        previous = Locale.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(previous)
        DisplayLocale.refresh()
        Dispatchers.resetMain()
    }

    @Test
    fun theSearchFieldShowsEachTypedLetterAtOnce() = runTest(dispatcher) {
        // The filter runs on a background dispatcher that has not caught up:
        // the field must still show what was typed, else it resets its
        // cursor and the next letters land in front ("tree" -> "reet").
        val lagging = StandardTestDispatcher(testScheduler)
        val vm = TransactionsViewModel(core = FakeCore(), compute = lagging)
        backgroundScope.launch { vm.filter.collect {} }
        vm.onSearchChanged("t")
        assertEquals("t", vm.searchText)
        vm.onSearchChanged("tr")
        assertEquals("tr", vm.searchText)
        advanceUntilIdle()
        assertEquals("tr", vm.filter.value.query)
    }

    @Test
    fun walletRowsReformatWhenTheDisplayLocaleChanges() = runTest(dispatcher) {
        Locale.setDefault(Locale.US)
        DisplayLocale.refresh()
        val core = FakeCore()
        core.allWalletsFeed.post(arrayListOf(Wallet(0, "EUR", 1011.59, moneySpent = 1011.59, isCard = true, typeString = "CASHBACK")))
        core.walletsFeed.post(arrayListOf())
        val vm = WalletsViewModel(core = core, compute = dispatcher)
        val job = backgroundScope.launch { vm.allRows.collect {} }
        assertEquals("1,011.59 €", vm.allRows.value.single().assetValueText)

        Locale.setDefault(Locale.GERMANY)
        DisplayLocale.refresh()
        assertEquals("1.011,59 €", vm.allRows.value.single().assetValueText)
        job.cancel()
    }

    @Test
    fun walletTransactionRowsReformatWhenTheDisplayLocaleChanges() = runTest(dispatcher) {
        Locale.setDefault(Locale.US)
        DisplayLocale.refresh()
        val core = FakeCore()
        val deposit = Transaction(
            transactionId = 1, description = "Deposit", walletId = 7, date = LocalDateTime(1970, 1, 1, 0, 0), currencyType = "EUR",
            amount = 1011.59, nativeAmount = 1011.59, transactionType = null,
        )
        core.transactionsFeed.post(arrayListOf(deposit))
        core.cardTransactionsFeed.post(arrayListOf())
        val vm = TransactionsViewModel(core = core, compute = dispatcher)
        val rows = vm.rowsForWallet(flowOf(7))
        val job = backgroundScope.launch { rows.collect {} }
        assertEquals("1,011.59 €", rows.value.single().nativeAmount)

        Locale.setDefault(Locale.GERMANY)
        DisplayLocale.refresh()
        assertEquals("1.011,59 €", rows.value.single().nativeAmount)
        job.cancel()
    }

    /** Back from a trade composes the page anew: its first frame needs the rows, or the scroll position is lost. */
    @Test
    fun thePositionPageHasItsRowsAtOnceWhenItComesBack() = runTest(dispatcher) {
        val core = FakeCore()
        val deposit = Transaction(
            transactionId = 1, description = "Deposit", walletId = 7, date = LocalDateTime(1970, 1, 1, 0, 0), currencyType = "EUR",
            amount = 1.0, nativeAmount = 1.0, transactionType = null,
        )
        core.transactionsFeed.post(arrayListOf(deposit))
        core.cardTransactionsFeed.post(arrayListOf())
        val vm = TransactionsViewModel(core = core, compute = dispatcher)
        vm.selectWallet(7)
        val firstVisit = backgroundScope.launch { vm.walletRows.collect {} }
        firstVisit.cancel()
        assertEquals(1, vm.walletRows.value.size)
    }
}
