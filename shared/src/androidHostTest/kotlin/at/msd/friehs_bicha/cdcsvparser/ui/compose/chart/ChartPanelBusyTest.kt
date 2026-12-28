package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries as CoreChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The chart panel reads a part's spent series in composition effects: a
 * busy core (a long import holds the core thread past the 30 s wait) must
 * be asked again, never throw into the composition.
 */
class ChartPanelBusyTest {

    /** So many of the next spent reads find the core busy. */
    private class BusyCore(private var busyReads: Int) : CoreSource {
        override val isCoreInitialized = true
        override val lastFailedLines = 0
        override val lastDuplicateSkips = 0L
        override val errorCounter = CoreFeed<Int>()
        override val parsedDataFeed = CoreFeed<ParseData>()
        override val chartSeriesFeed = CoreFeed<CoreChartSeries>()
        override val transactionsFeed = CoreFeed<ArrayList<Transaction>>()
        override val cardTransactionsFeed = CoreFeed<ArrayList<Transaction>>()
        override val walletsFeed = CoreFeed<ArrayList<Wallet>>()
        override val allWalletsFeed = CoreFeed<ArrayList<Wallet>>()
        override val logFilePath = ""
        override fun <T> onCoreThread(block: () -> T): T = block()
        override suspend fun subDailySpentSeries(windowSeconds: Int, fromEpoch: Long) = listOf("all")
        override suspend fun subDailyWalletSeries(windowSeconds: Int, fromEpoch: Long) = emptyList<String>()
        override suspend fun spentOf(currencies: Collection<String>, windowSeconds: Int): List<String> =
            if (busyReads-- > 0) throw CoreBusyException(TimeoutException()) else listOf("2026-12-01;12.5")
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

    private val keys = setOf("BTC")

    @Test
    fun busyCoreIsAskedAgainForThePartSpent() = runBlocking {
        assertEquals(keys, partSpentOf(BusyCore(busyReads = 1), keys)?.first)
    }

    @Test
    fun busyCoreIsAskedAgainForTheSubDailySpent() = runBlocking {
        assertEquals(listOf("2026-12-01;12.5"), subDailySpentOf(BusyCore(busyReads = 1), ChartPart.CRYPTO, keys, 3600))
    }

    @Test
    fun answeringCorePassesThrough() = runBlocking {
        val core = BusyCore(busyReads = 0)
        val (tagged, points) = partSpentOf(core, keys)!!
        assertEquals(keys, tagged)
        assertEquals(12.5, points.single().value, 0.0)
        assertEquals(listOf("2026-12-01;12.5"), subDailySpentOf(core, ChartPart.CRYPTO, keys, 3600))
        assertEquals(listOf("all"), subDailySpentOf(core, ChartPart.ALL, keys, 3600))
    }
}
