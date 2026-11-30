package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.StockHoldingLine
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreSheet
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.SheetSource
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.compose.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The overview's hero state: the net-worth headline + the point-in-time
 * delta chip (the core's snapshot lines over the tracked series) and the
 * sign-in state of the empty-state cloud button.
 */
class HeroViewModel(
    private val core: CoreSource = Core,
    private val sheet: SheetSource = CoreSheet,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val signedIn: () -> Boolean = { FirebaseAuth.getInstance().currentUser != null },
) : ViewModel() {

    var chartSeries by mutableStateOf<ChartSeries?>(null)
        private set
    var sheetLines by mutableStateOf<List<String>>(emptyList())
        private set
    var basis by mutableStateOf(DeltaBasis.DAY)
        private set
    var summary by mutableStateOf<SummaryDelta?>(null)
        private set
    var isSignedIn by mutableStateOf(signedIn())
        private set

    val seriesCursor = CoreFeed.Cursor()

    /** The sheet's stock holdings, read together with [sheetLines]. */
    private var stockHoldings: List<StockHoldingLine> = emptyList()

    init {
        refreshSheetLines()
    }

    /**
     * Re-reads the snapshot lines + the holdings. The reads join the
     * cpp-core thread, which an import keeps busy for seconds: never on
     * the main thread.
     */
    fun refreshSheetLines() {
        viewModelScope.launch {
            val (lines, holdings) = withContext(io) {
                sheet.netWorthSnapshot() to
                    sheet.sheetLines(StockHoldingLine.KIND).mapNotNull { StockHoldingLine.parse(it) }
            }
            stockHoldings = holdings
            sheetLines = lines
        }
    }

    /** Every core post (fast-start readiness, a new import, a price pass) re-reads the snapshot lines. */
    fun onChartSeries(series: ChartSeries) {
        chartSeries = series
        refreshSheetLines()
        attachSummaryHistoryPass(series)
    }

    fun onResume(context: Context) {
        // The cards + headline are from the last price pass; re-post in the
        // background when the cache holds newer or no longer fresh prices.
        core.refreshPricesIfStale()
        isSignedIn = signedIn()
        ImportDispatch.refreshHistory(context)
        // The delta-basis toggle lives on the settings destination.
        basis = if (PreferenceHelper.getDeltaBasis30d(context)) DeltaBasis.THIRTY_DAYS else DeltaBasis.DAY
    }

    private fun attachSummaryHistoryPass(series: ChartSeries) {
        val walletDays = parseWalletSeries(series.wallet)
        val currencies = walletDays.keys.toList()
        if (currencies.isEmpty()) return
        val startDay = walletDays.values.flatten().minOf { it.date }
        val rangeDays = ((LocalDate.now().toEpochDay() - startDay.toEpochDay()).coerceAtLeast(0) + 1).toInt()
        PriceHistoryPass.ensureAll(currencies, rangeDays, null)
    }

    /** Rebuilds the hero from the series, the published history, the basis and the snapshot lines. */
    fun rebuildSummary(history: Map<String, at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices>) {
        val series = chartSeries
        if (series == null) {
            summary = null
            return
        }
        val currencies = parseWalletSeries(series.wallet).keys.toList()
        if (currencies.isEmpty()) {
            summary = null
            return
        }
        summary = SummaryDelta.deltaChipSnapshot(
            walletSeries = series.wallet,
            history = history.mapValues { it.value.points },
            livePrices = AssetValue.getInstance().getPricesFromCache(currencies),
            today = LocalDate.now(),
            basis = basis,
            sheetLines = sheetLines,
            stockHoldings = stockHoldings,
            stockHistory = StockPriceStore.history(),
            stockPrices = StockPriceStore.currentPrices(),
        )
    }
}
