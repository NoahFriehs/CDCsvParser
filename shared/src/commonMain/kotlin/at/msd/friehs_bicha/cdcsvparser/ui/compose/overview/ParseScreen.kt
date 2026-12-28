package at.msd.friehs_bicha.cdcsvparser.ui.compose.overview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartPanel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SpendScope
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.Motion
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab

/**
 * Parse/overview screen (Compose). Metric cards + the chart panel
 * (selectable series + time frame, data from the core's daily ledger
 * series) drawn with Vico. All state collection stays in the overview
 * destination, which pushes plain values down.
 */
@Composable
fun ParseScreen(
    isParsing: Boolean,
    /**
     * Typed parse cards (null = not posted yet). The card shape
     * (`assets == null` = no crypto) renders only the money-spent card;
     * the standard shape renders the 2x2. The transport tokens "no
     * internet connection" and "prices loading" arrive in the fields and
     * are re-mapped to friendly strings ([displayValue]).
     */
    data: ParseData?,
    /** P/L value rendered in this color (already resolved for the sign). */
    profitLossColor: Color,
    /** Attribution footer stays up unless the core explicitly hid it (no crypto). */
    attributionVisible: Boolean,
    /** Raw "series;YYYY-MM-DD;value" daily lines from the core (all 4 series). */
    dailySeries: List<String>,
    /** Raw "CUR;YYYY-MM-DD;balance;bonus" per-wallet daily lines: the
     *  basis for historical (point-in-time) pricing of the stock series. */
    walletSeries: List<String>,
    uncostedSeries: List<String> = emptyList(),
    /** The chart's net-worth inputs (bank balances, sheet values), see [ChartSeries][at.msd.friehs_bicha.cdcsvparser.core.ChartSeries]. */
    netWorthSeries: Pair<List<String>, List<String>> = emptyList<String>() to emptyList(),
    /** The core's spending days (card + bank), see [parseSpendDays]. */
    spendingDays: List<String> = emptyList(),
    /** ISIN -> fund name: the chart's wallet chips show the name. */
    walletNames: Map<String, String> = emptyMap(),
    /** Fetched daily EUR price history per currency (may arrive in parts). */
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    /** Refined intraday EUR points per currency (pass phase 3;
     *  empty until a pass has fetched them). */
    intraday: Map<String, IntradayHistory.IntradayData>,
    /** (done, total) of the history fetch pass, or null before it starts. */
    historyProgress: Pair<Int, Int>?,
    /** Live prices (the ones the cards use) - pin the bucket that contains
     *  today so its point equals the card total. */
    currentPrices: Map<String, Double>,
    /** The asset cards show the offline placeholder. */
    noInternet: Boolean,
    /** The money-spent tile's scope chip (card and bank payments in one
     *  model only); null = no selection yet. Owned by `OverviewViewModel` on
     *  purpose: a recreated screen re-reads it, so the selection survives
     *  navigation round-trips and theme toggles. */
    spendScope: SpendScope? = null,
    onSpendScopeChanged: (SpendScope) -> Unit = {},
    /** The chart panel's wallet scope (currency); null = the aggregate view.
     *  Owned by `OverviewViewModel` on purpose: a recreated screen re-reads
     *  it, so the selection survives navigation round-trips and theme toggles. */
    chartWalletScope: String? = null,
    onChartWalletScopeChanged: (String?) -> Unit = {},
    /**
     * How many history files the live model was built from (null = a
     * plain single import, the badge is hidden). Tap = the pre-checked
     * multi-select dialog (re-import the union, or edit it).
     */
    combinedFileCount: Int? = null,
    onCombinedBadgeClick: () -> Unit = {},
    /** Native currency → Crypto.com rows still in that currency (no EUR rate yet). */
    fxUnconverted: Map<String, Int> = emptyMap(),
    /** Content above the cards (the overview's net-worth hero). */
    header: @Composable () -> Unit = {},
    /** Content under the tiles (performance, top holdings, allocation, spending). */
    footer: @Composable () -> Unit = {},
    /** The core surface the chart frames read. */
    core: CoreSource = Core,
) {
    // Single header bar: the tab shell's top app bar carries the title and
    // the actions; a header row here would double it and leave a dead band
    // between the bar and the cards.
    val scrollState = rememberScrollState()
    ScrollToTopOnReselect(TopTab.OVERVIEW, scrollState)
    Scaffold { padding ->
        // 001: the content is only guaranteed to fit in portrait phone
        // height - in landscape / split / small windows it must scroll
        // instead of clipping the chart + buttons away forever.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pcVerticalScroll(scrollState)
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            ParsingProgress(isParsing)

            header()

            // MOD 2.6: the panel reveals after the data posts.
            AnimatedVisibility(
                visible = dailySeries.isNotEmpty(),
                enter = Motion.sectionEnter(),
                exit = Motion.sectionExit(),
            ) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    // The value chart right under the headline, as in a broker app.
                    ChartPanel(
                        dailySeries = dailySeries,
                        walletSeries = walletSeries,
                        uncostedSeries = uncostedSeries,
                        netWorthSeries = netWorthSeries,
                        spendingDays = spendingDays,
                        walletNames = walletNames,
                        history = history,
                        intraday = intraday,
                        historyProgress = historyProgress,
                        currentPrices = currentPrices,
                        noInternet = noInternet,
                        walletScope = chartWalletScope,
                        onWalletScopeChanged = onChartWalletScopeChanged,
                        core = core,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            CombinedBadge(combinedFileCount, onCombinedBadgeClick)

            MetricTiles(data, dailySeries, profitLossColor, spendScope, onSpendScopeChanged)

            footer()

            ParseNotes(data, fxUnconverted)

            if (attributionVisible) {
                Spacer(Modifier.height(32.dp))
                Text(
                    text = attributionAnnotatedString(),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
