package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.core.cloudSignedIn
import at.msd.friehs_bicha.cdcsvparser.core.untilCoreAnswers
import at.msd.friehs_bicha.cdcsvparser.price.DisplayRates
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreSheet
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.SheetSource
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.platform.HomeWidgets
import at.msd.friehs_bicha.cdcsvparser.ui.platform.homeWidgets
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * The overview's hero state: the net-worth headline + the point-in-time
 * delta chip (the core's snapshot lines over the tracked series) and the
 * sign-in state of the empty-state cloud button.
 */
class HeroViewModel(
    private val core: CoreSource = Core,
    private val sheet: SheetSource = CoreSheet,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val signedIn: () -> Boolean = ::cloudSignedIn,
    /** True while the history pass still publishes (the hero is not final yet). */
    private val historyRunning: () -> Boolean = { PriceHistoryPass.running.value },
    /** Receives the hero's figures + the sparkline for the home-screen widget. */
    private val widgetSink: (SummaryDelta, List<Double>) -> Unit = { summary, spark ->
        homeWidgets?.heroChanged(summary, spark)
    },
    /** Asks the "this month" widget to re-read the month after a core post. */
    private val monthSink: () -> Unit = { homeWidgets?.monthChanged() },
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

    private var widgetJob: Job? = null
    private var linesJob: Job? = null

    init {
        refreshSheetLines()
    }

    /**
     * Re-reads the snapshot lines. The read joins the
     * cpp-core thread, which an import keeps busy for seconds: never on
     * the main thread. The newest call replaces one still waiting.
     */
    fun refreshSheetLines() {
        linesJob?.cancel()
        linesJob = viewModelScope.launch {
            sheetLines = withContext(io) { untilCoreAnswers { sheet.netWorthSnapshot() } }
        }
    }

    /** Every core post (fast-start readiness, a new import, a price pass) re-reads the snapshot lines. */
    fun onChartSeries(series: ChartSeries) {
        chartSeries = series
        refreshSheetLines()
        monthSink()
        attachSummaryHistoryPass(series)
    }

    fun onResume() {
        // The cards + headline are from the last price pass; re-post in the
        // background when the cache holds newer or no longer fresh prices.
        core.refreshPricesIfStale()
        // The display currency's rate has its own age limit; first fetched here when the start was offline.
        viewModelScope.launch(Dispatchers.IO) { runCatching { DisplayRates.loadAndRefresh() } }
        isSignedIn = signedIn()
        ImportDispatch.refreshHistory()
        // The delta-basis toggle lives on the settings destination.
        basis = if (UiPrefs.deltaBasis30d) DeltaBasis.THIRTY_DAYS else DeltaBasis.DAY
    }

    private fun attachSummaryHistoryPass(series: ChartSeries) = viewModelScope.launch(io) {
        val walletDays = parseWalletSeries(series.wallet)
        val currencies = walletDays.keys.toList()
        if (currencies.isEmpty()) return@launch
        val startDay = walletDays.values.flatten().minOf { it.date }
        val rangeDays = ((LocalDate.now().toEpochDays() - startDay.toEpochDays()).coerceAtLeast(0) + 1).toInt()
        PriceHistoryPass.ensureAll(currencies, rangeDays, null)
    }

    /** Rebuilds the hero from the series, the published history, the basis and the snapshot lines. */
    suspend fun rebuildSummary(history: Map<String, at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices>) {
        val series = chartSeries
        if (series == null) {
            summary = null
            return
        }
        val basis = basis
        val sheetLines = sheetLines
        val today = LocalDate.now()
        // Off the main thread: the price pass re-runs this every few hundred ms.
        val inputs = withContext(io) {
            val currencies = parseWalletSeries(series.wallet).keys.toList()
            // Bank accounts and the balance sheet are net worth without any wallet;
            // with nothing at all there is no figure to show.
            val snapshot = sheetLines.firstNotNullOfOrNull { NetWorthSnapshot.parse(it) }
            val nothing = snapshot == null || (snapshot.netWorthEur == 0.0 && snapshot.liabilitiesEur == 0.0)
            if (currencies.isEmpty() && nothing) return@withContext null
            val points = history.mapValues { it.value.points }
            val livePrices = HeldPrices.fromCache(currencies)
            val built = SummaryDelta.deltaChipSnapshot(
                walletSeries = series.wallet,
                history = points,
                livePrices = livePrices,
                today = today,
                basis = basis,
                sheetLines = sheetLines,
            )
            Triple(built, points, livePrices)
        }
        if (inputs == null) {
            summary = null
            return
        }
        val (built, points, livePrices) = inputs
        summary = built
        if (built != null) publishToWidget(built, series.wallet, points, livePrices, today)
    }

    /**
     * Hands the shown figures to the widget once the history pass settles:
     * every published symbol rebuilds the hero, the widget needs only the
     * final state (a half-priced chip would replace a good one).
     */
    private fun publishToWidget(
        built: SummaryDelta,
        wallet: List<String>,
        points: Map<String, List<Pair<Long, Double>>>,
        livePrices: Map<String, Double>,
        today: LocalDate,
    ) {
        widgetJob?.cancel()
        widgetJob = viewModelScope.launch(io) {
            delay(WIDGET_SETTLE_MS)
            if (historyRunning()) return@launch
            val spark = SummaryDelta.dailyValues(wallet, points, livePrices, today, HomeWidgets.SPARK_DAYS)
            widgetSink(built, spark)
        }
    }

    private companion object {
        const val WIDGET_SETTLE_MS = 2_000L
    }
}
