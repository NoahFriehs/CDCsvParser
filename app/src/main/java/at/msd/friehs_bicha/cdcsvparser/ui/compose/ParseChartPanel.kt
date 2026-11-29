package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import java.time.LocalDate

/**
 * The chart panel (point-in-time historical pricing): series picker +
 * time-frame picker + range picker (presets and a custom date range, all
 * M3) and a selection tooltip above the chart. The spent series buckets the
 * core's daily flow; the stock series (value / P/L / rewards) value every
 * bucket with the prices valid at its end date (see
 * [historicalStockSeries]), using the fetched daily price history plus the
 * live prices for today's bucket. Selection state is local UI state;
 * switching is network-free.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChartPanel(
    dailySeries: List<String>,
    walletSeries: List<String>,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    /** Refined intraday points per symbol (pass phase 3). */
    intraday: Map<String, IntradayHistory.IntradayData>,
    historyProgress: Pair<Int, Int>?,
    currentPrices: Map<String, Double>,
    noInternet: Boolean,
    /** The wallet scope (currency); null = the aggregate view. Owned by the
     *  fragment (survives view recreation), see [ParseScreen]. */
    walletScope: String?,
    onWalletScopeChanged: (String?) -> Unit,
    core: CoreSource = Core,
) {
    val seriesData = remember(dailySeries) { parseDailySeries(dailySeries) }
    val walletData = remember(walletSeries) { parseWalletSeries(walletSeries) }
    // The aggregate (all-wallets) chart keeps the legacy crypto-only
    // scope: the EUR cash buffer is now a first-class per-wallet scope
    // entry (face value) and shows up in the scope row, but it must not
    // leak into the aggregate value line - that line stays byte-
    // identical to the pinned card / 4-line total, which excludes the
    // buffer. The explicit filter is the app-side scope decision (the
    // core emits the buffer in the per-wallet family now).
    val walletDataCryptoOnly = remember(walletData) { walletData.filterKeys { it != "EUR" } }
    // A re-parse replaces the ledger: a stored scope the new file does not
    // contain falls back to the aggregate view (and clears the stored
    // selection so a later file does not silently re-activate it).
    val activeScope = walletScope?.takeIf { currency -> walletData[currency] != null }
    LaunchedEffect(walletData) {
        if (activeScope == null && walletScope != null) onWalletScopeChanged(null)
    }
    var selectedSeries by remember { mutableStateOf(ChartSeries.SPENT) }
    // The Σ toggle (series row): the SPENT series as the running total
    // from the export's start, instead of the per-bucket flow. Local UI
    // state like the selection (resets on rotation); it only ever affects
    // how the spent series is computed.
    var spentCumulative by remember { mutableStateOf(false) }
    // "All" draws the series overlaid; in that mode the four
    // single-series chips become visibility toggles (allVisible).
    var isAll by remember { mutableStateOf(false) }
    var allVisible by remember { mutableStateOf<Set<ChartSeries>>(ChartSeries.entries.toHashSet()) }
    var timeFrame by remember { mutableStateOf(TimeFrame.MONTH) }
    var range by remember { mutableStateOf(ChartRange.ALL) }
    var customRange by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    /** The touched bucket (tooltip); null = nothing selected. */
    var selectedPoint by remember { mutableStateOf<ChartPoint?>(null) }
    /** The touched bucket in "All" mode (which series + which bucket). */
    var overlaySelection by remember { mutableStateOf<Pair<ChartSeries, ChartPoint>?>(null) }
    var showRangeDialog by remember { mutableStateOf(false) }
    var showValuesDialog by remember { mutableStateOf(false) }
    val today = remember { LocalDate.now() }
    val priceSeriesMap = remember(history) {
        history.mapValues { PriceSeries(it.value.points) }
    }
    // The last ledger transaction date - label-only now (the intraday
    // frames no longer anchor to it; see the note's "data until").
    val lastTxDate = walletData.values.flatten().maxOfOrNull { it.date }
    val historical = remember(walletDataCryptoOnly, priceSeriesMap, seriesData, timeFrame, currentPrices) {
        historicalStockSeries(
            walletSeries = walletDataCryptoOnly,
            prices = priceSeriesMap,
            spentPoints = seriesData[ChartSeries.SPENT].orEmpty(),
            frame = timeFrame,
            today = today,
            currentPrices = currentPrices,
        )
    }
    // The visible span. The custom range (when active) wins
    // over the preset row; presets are start-only limits.
    val rangeStart: LocalDate?
    val rangeEnd: LocalDate?
    // Delegated state: no smart cast - copy to a local first.
    val custom = customRange
    if (custom != null) {
        rangeStart = custom.first
        rangeEnd = custom.second
    } else {
        rangeStart = range.startDate(today)
        rangeEnd = null
    }
    // The INTRADAY frames (6 h / 15 m) are a TIME SPAN that ends at NOW
    // for every export - fresh or stale. An export can be older than the
    // frame window: the core's opening line for the carried position +
    // the flat-carry re-pricing cover that gap - the price axis is
    // independent of ledger activity. The CUSTOM range narrows this span
    // (never widens it: the frame span is the floor, so the presets - all
    // wider - keep it untouched); the note below explains the window.
    // The core sub-daily rows are fetched lazily here - the core replay is
    // in-memory and fast - keyed on the frame and a re-parse.
    // [nowTsSec] is re-keyed on the data flowing into the chart (a
    // re-parse, the price pass publishing), not on a clock tick: day
    // rollover resolves on the next such recomposition (the same day-keyed
    // semantics as the price pass's cache).
    val nowTsSec = remember(walletData, history, intraday) {
        System.currentTimeMillis() / 1000L
    }
    val intradayFrame = timeFrame.intradayFrame
    // The visible intraday window: the frame's default span narrowed by
    // the active range. Null on the daily frames, OR when the narrowing
    // leaves no slot - the panel then shows the empty state and no note.
    val window = remember(nowTsSec, intradayFrame, rangeStart, rangeEnd) {
        intradayFrame?.let { intradayWindow(nowTsSec, it, rangeStart, rangeEnd) }
    }
    val fromEpoch = window?.first
    var subDaily by remember { mutableStateOf<Pair<List<String>, List<String>>?>(null) }
    LaunchedEffect(intradayFrame, walletSeries, fromEpoch) {
        val frame = intradayFrame ?: return@LaunchedEffect
        val cut = fromEpoch ?: return@LaunchedEffect
        // The spent flow is fetched for the FULL LEDGER (`fromEpoch = 0` -
        // the core emits only non-zero-flow slots, so the transfer stays
        // sparse): the P/L series must be inception-referenced in every
        // frame (one statistic, any view), and the Σ view carries the
        // pre-window total into the window's first slot. The visible
        // SPENT flow line is windowed in Kotlin ([windowedSpentFlow]). The
        // stock rows stay windowed (the frame window ends at now by
        // design).
        subDaily = core.subDailySpentSeries(frame.windowSeconds, 0L) to
            core.subDailyWalletSeries(frame.windowSeconds, cut)
    }
    // The STOCK series of an intraday frame, computed for ALL
    // series at once (independent of the single-series selection).
    val intradayStock: HistoricalSeries? = remember(
        subDaily, timeFrame, history, intraday, currentPrices, nowTsSec,
    ) {
        val frame = timeFrame.intradayFrame ?: return@remember null
        val sub = subDaily ?: return@remember null
        val win = window ?: return@remember null // narrowed window empty
        intradaySeries(
            subSpentRows = sub.first,
            // Legacy crypto-only aggregate scope (see the daily twin
            // above): the EUR buffer line is not part of the total.
            subWalletRows = sub.second.filterNot { it.startsWith("EUR;") },
            intraday = intraday.mapValues { it.value.points },
            daily = history.mapValues { it.value.points },
            livePrices = currentPrices,
            nowTsSec = nowTsSec,
            frame = frame,
            windowStart = win.first,
            windowEnd = win.last,
        )
    }
    // ALL FOUR series of the current frame as (points, estimated prefix)
    // (single mode just picks its own entry; "All" aligns and
    // overlays the visible ones). The spent flow comes from the daily
    // core rows on the daily frames (bucketed + ranged) and from the
    // windowed sub-daily rows on the intraday frames.
    val frameSeries: Map<ChartSeries, Pair<List<ChartPoint>, Int>> = remember(
        seriesData, historical, intradayStock, subDaily, timeFrame, rangeStart, rangeEnd,
        spentCumulative,
    ) {
        val m = LinkedHashMap<ChartSeries, Pair<List<ChartPoint>, Int>>()
        val frame = intradayFrame
        if (frame != null) {
            val win = window ?: return@remember m // narrowed window empty
            val sub = subDaily ?: return@remember m // core rows not in yet
            // sub.first is the FULL-LEDGER flow (see the fetch above): Σ
            // ON re-shapes it into the running total on the window grid
            // (the pre-window slots carry in); Σ OFF windows it to the
            // visible span so the flow line keeps showing only the window.
            m[ChartSeries.SPENT] = if (spentCumulative) {
                intradaySpentCumulative(
                    parseSubDailySpent(sub.first), nowTsSec, frame, win.first, win.last,
                ) to 0
            } else {
                windowedSpentFlow(parseSubDailySpent(sub.first), win.first) to 0
            }
            val rs = intradayStock
            if (rs != null) {
                m[ChartSeries.VALUE] = rs.value to rs.estimatedCount
                m[ChartSeries.PL] = rs.pl to rs.estimatedCount
                m[ChartSeries.BONUS] = rs.bonus to rs.estimatedCount
            }
        } else {
            val est = historical.estimatedCount
            // Σ ON: prefix sum over the FULL-HISTORY buckets first, limit
            // afterwards - the first visible bucket carries all pre-window
            // spend (inception reference).
            m[ChartSeries.SPENT] = limitRange(
                if (spentCumulative) {
                    cumulative(
                        bucketize(seriesData[ChartSeries.SPENT].orEmpty(), timeFrame, isFlow = true),
                    )
                } else {
                    bucketize(seriesData[ChartSeries.SPENT].orEmpty(), timeFrame, isFlow = true)
                },
                0,
                timeFrame,
                rangeStart,
                rangeEnd,
            )
            m[ChartSeries.VALUE] = limitRange(historical.value, est, timeFrame, rangeStart, rangeEnd)
            m[ChartSeries.PL] = limitRange(historical.pl, est, timeFrame, rangeStart, rangeEnd)
            m[ChartSeries.BONUS] = limitRange(historical.bonus, est, timeFrame, rangeStart, rangeEnd)
        }
        m
    }
    // "All" mode - the overlay grid + the visible series
    // projected onto it (null outside All mode).
    val overlay: Pair<List<String>, List<AlignedSeries>>? = remember(frameSeries, allVisible, isAll) {
        if (!isAll) return@remember null
        alignOverlay(
            allVisible.map { s ->
                val (pts, est) = frameSeries[s] ?: (emptyList<ChartPoint>() to 0)
                OverlaySeries(s, pts, est)
            },
        )
    }
    // The selected wallet's ONE valued-balance line (null = no scope, or
    // the intraday frame's rows not loaded yet).
    // Same range semantics as the aggregate: the daily frames go through
    // the shared [limitRange], the intraday frame already carries the
    // narrowed window in its rows.
    val walletLine: Pair<List<ChartPoint>, Int>? = remember(
        walletData, priceSeriesMap, subDaily, history, intraday, currentPrices,
        nowTsSec, window, timeFrame, rangeStart, rangeEnd, activeScope,
    ) {
        val scope = activeScope ?: return@remember null
        if (intradayFrame != null) {
            val sub = subDaily ?: return@remember null
            val win = window ?: return@remember null // narrowed window empty
            walletIntradayValueSeries(
                subWalletRows = sub.second,
                intraday = intraday.mapValues { it.value.points },
                daily = history.mapValues { it.value.points },
                cur = scope,
                livePrices = currentPrices,
                nowTsSec = nowTsSec,
                frame = intradayFrame,
                windowStart = win.first,
                windowEnd = win.last,
            )?.let { it.value to it.estimatedCount }
        } else {
            walletValueSeries(
                walletSeries = walletData,
                prices = priceSeriesMap,
                cur = scope,
                frame = timeFrame,
                today = today,
                currentPrices = currentPrices,
            )?.let { limitRange(it.value, it.estimatedCount, timeFrame, rangeStart, rangeEnd) }
        }
    }
    // Wallet mode draws the single wallet line; "All" mode draws the
    // overlay; everything else the single aggregate series. In-wallet-mode
    // keys off the SCOPE (the selection), not off the line's presence:
    // while the intraday frame's rows are still loading, walletLine is
    // null and the panel shows its empty state with the wallet chip kept
    // selected, instead of flickering back to the aggregate view.
    val inWalletMode = activeScope != null
    val useOverlay = !inWalletMode && isAll
    val (points, estimatedCount) = if (inWalletMode)
        walletLine ?: (emptyList<ChartPoint>() to 0)
        else frameSeries[selectedSeries] ?: (emptyList<ChartPoint>() to 0)
    val visibleStock = when {
        inWalletMode -> true   // the wallet line is a valued (stock) line
        isAll -> allVisible.any { !it.isFlow }
        else -> !selectedSeries.isFlow
    }
    val historyIncomplete = visibleStock &&
        historyProgress != null &&
        historyProgress.first < historyProgress.second
    // ---- Non-graphical data path (accessibility) ----
    // The series the panel currently DRAWS - the summary (announced on the
    // chart node) and the "show values" list both read this, so the screen
    // reader and the data table describe exactly what the pixels show. Same
    // data source as the chart render below. Function-level so the dialog
    // (outside the panel column) sees it.
    val a11ySeries: List<ChartValueSeries> = when {
        inWalletMode -> listOf(ChartValueSeries(activeScope ?: "", points))
        useOverlay -> {
            val grid = overlay?.first.orEmpty()
            val visible = overlay?.second.orEmpty().filter { it.values.isNotEmpty() }
            val list = ArrayList<ChartValueSeries>(visible.size)
            for (s in visible) {
                list.add(
                    ChartValueSeries(
                        label = stringResource(s.series.labelRes),
                        points = s.values.mapIndexed { i, v ->
                            ChartPoint(grid.getOrNull(i) ?: "", v)
                        },
                    ),
                )
            }
            list
        }
        else -> listOf(ChartValueSeries(stringResource(selectedSeries.labelRes), points))
    }
    val hasChartData = a11ySeries.any { it.points.isNotEmpty() }
    // Localized per-series lines (composable calls, so no lambda).
    val summaryParts = ArrayList<String>()
    for (stats in chartSeriesStats(a11ySeries)) {
        summaryParts.add(
            stringResource(
                R.string.chart_series_summary,
                stats.label,
                bucketLabel(stats.firstKey, timeFrame),
                bucketLabel(stats.lastKey, timeFrame),
                formatAmountToString(stats.min),
                formatAmountToString(stats.max),
                formatAmountToString(stats.latest),
            ),
        )
    }
    val chartSummary = summaryParts.joinToString("; ")

    // Theme the chart explicitly - MPAndroidChart's renderers
    // hard-code light-mode colors (black axis labels), unreadable on the
    // dark surface.
    val lineColor = toArgbInt(MaterialTheme.colorScheme.primary)
    val labelColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = toArgbInt(MaterialTheme.colorScheme.surfaceVariant)
    // One clearly distinct color per series for the overlay
    // (brand primary/secondary/tertiary + a green for P/L).
    val seriesColors: Map<ChartSeries, Int> = linkedMapOf(
        ChartSeries.VALUE to toArgbInt(MaterialTheme.colorScheme.primary),
        ChartSeries.SPENT to toArgbInt(MaterialTheme.colorScheme.secondary),
        ChartSeries.PL to toArgbInt(chartPlColor()),
        ChartSeries.BONUS to toArgbInt(MaterialTheme.colorScheme.tertiary),
    )

    // The custom range never goes before the first activity day.
    val firstActivity = remember(seriesData, walletData) {
        (walletData.values.flatten().map { it.date } +
            seriesData.values.flatten().map { it.date }).minOrNull() ?: today
    }

    Column {
        Text(
            text = stringResource(R.string.overview_charts),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        // 021: the series chips live in a plain horizontal scroll Row of
        // natural-width [SeriesChip]s. A SingleChoiceSegmentedButtonRow was
        // not usable here: M3's row force-weights its segments, and under
        // the scroll container's unbounded width constraint it inflated
        // each of the six segments to ~1/3 screen (three chips hidden
        // behind a scroll with no affordance, off-viewport chips absent
        // from the a11y hierarchy); a plain weighted Row instead collapses
        // weighted children to its (zero) min size. The selectableGroup
        // semantics and the negative border overlap mirror M3's own row.
        Row(
            modifier = Modifier
                .selectableGroup()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(-SegmentedButtonDefaults.BorderWidth),
        ) {
            // The "All" segment + the four series; in All mode
            // the four act as visibility toggles (the last visible one
            // can not be turned off), tapping "All" again exits. The Σ
            // toggle (spent as the running total) rides the same row -
            // disabled whenever the SPENT series is not visible; the
            // scroll keeps the six segments reachable on narrow screens.
            val total = ChartSeries.entries.size + 2
            // Wallet mode draws ONE line (the selected wallet's valued
            // balance): the aggregate series selection is meaningless there,
            // so the whole row is disabled - the selection state itself is
            // untouched and comes back when the wallet scope is cleared.
            val seriesRowEnabled = !inWalletMode
            SeriesChip(
                selected = if (seriesRowEnabled) isAll else false,
                enabled = seriesRowEnabled,
                onClick = {
                    isAll = !isAll
                    allVisible = ChartSeries.entries.toHashSet()
                    selectedPoint = null
                    overlaySelection = null
                },
                shape = SegmentedButtonDefaults.itemShape(0, total),
                label = stringResource(R.string.series_all),
            )
            ChartSeries.entries.forEachIndexed { index, series ->
                SeriesChip(
                    selected = if (seriesRowEnabled)
                        if (isAll) series in allVisible else selectedSeries == series
                    else false,
                    enabled = seriesRowEnabled,
                    onClick = {
                        if (isAll) {
                            if (series in allVisible) {
                                if (allVisible.size > 1) allVisible = allVisible - series
                            } else {
                                allVisible = allVisible + series
                            }
                        } else {
                            selectedSeries = series
                        }
                        selectedPoint = null
                        overlaySelection = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(index + 1, total),
                    label = stringResource(series.labelRes),
                )
            }
            val spentVisible = if (isAll) ChartSeries.SPENT in allVisible
                else selectedSeries == ChartSeries.SPENT
            SeriesChip(
                selected = spentCumulative,
                enabled = spentVisible && seriesRowEnabled,
                onClick = {
                    spentCumulative = !spentCumulative
                    selectedPoint = null
                    overlaySelection = null
                },
                shape = SegmentedButtonDefaults.itemShape(ChartSeries.entries.size + 1, total),
                // The glyph is language-neutral; the localised name is the
                // accessibility label.
                label = "Σ",
                a11yLabel = stringResource(R.string.chart_cumulative_spent_cd),
            )
        }
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            TimeFrame.entries.forEachIndexed { index, frame ->
                SegmentedButton(
                    selected = timeFrame == frame,
                    onClick = {
                        timeFrame = frame
                        selectedPoint = null
                        overlaySelection = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, TimeFrame.entries.size),
                    modifier = Modifier.a11yTarget().selectionPopModifier(timeFrame == frame),
                ) {
                    Text(stringResource(frame.labelRes))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ChartRange.entries.forEachIndexed { index, r ->
                SegmentedButton(
                    selected = customRange == null && range == r,
                    onClick = {
                        range = r
                        customRange = null
                        selectedPoint = null
                        overlaySelection = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, ChartRange.entries.size),
                    modifier = Modifier.a11yTarget().selectionPopModifier(customRange == null && range == r),
                ) {
                    Text(stringResource(r.labelRes))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = { showRangeDialog = true },
            modifier = Modifier.fillMaxWidth().a11yTarget(),
        ) {
            Text(
                text = if (customRange != null) {
                    stringResource(
                        R.string.range_active,
                        shortDate(customRange!!.first),
                        shortDate(customRange!!.second),
                    )
                } else {
                    stringResource(R.string.range_custom)
                },
            )
        }
        if (hasChartData) {
            TextButton(
                onClick = { showValuesDialog = true },
                modifier = Modifier.fillMaxWidth().a11yTarget(),
            ) {
                Text(stringResource(R.string.chart_show_values))
            }
        }
        if (historyIncomplete) {
            val done = historyProgress!!.first
            val total = historyProgress!!.second
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.chart_history_loading, done, total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // The intraday frames only ever show their data window (the range
        // presets never restrict it further; the CUSTOM range narrows it,
        // and the note then names the actual span). The note also names
        // where the LEDGER data ends (last tx); the price half is live by
        // construction. No ledger at all -> no note, same when the
        // narrowed window is empty (the empty chart state below explains
        // itself).
        intradayFrame?.let { frame ->
            val win = window
            if (win != null) {
                lastTxDate?.let { date ->
                    val narrowed = win.first != intradayGridStart(nowTsSec, frame) ||
                        win.last != nowTsSec
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (narrowed) {
                            // Window dates are the first window day and the
                            // last slot's day (the end bound is exclusive -
                            // a day boundary or now, both day-safe).
                            stringResource(
                                R.string.chart_intraday_note_window,
                                shortDate(LocalDate.ofEpochDay(win.first / 86_400L)),
                                shortDate(LocalDate.ofEpochDay((win.last - 1) / 86_400L)),
                                shortDate(date),
                            )
                        } else {
                            stringResource(
                                R.string.chart_intraday_note,
                                frame.windowDays,
                                shortDate(date),
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            // Offline, and no price history to value the stock series from:
            // nothing to show (a cached history is still drawable offline).
            noInternet && visibleStock && history.isEmpty() -> Text(
                text = stringResource(R.string.no_internet_connection),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp)
                    .padding(vertical = 48.dp),
            )

            (if (useOverlay) overlay?.first.isNullOrEmpty() else points.isEmpty()) -> Text(
                text = stringResource(R.string.chart_no_data),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp)
                    .padding(vertical = 48.dp),
            )

            else -> {
                val (overlayGrid, overlayAligned) =
                    overlay ?: (emptyList<String>() to emptyList<AlignedSeries>())
                // The tooltip is a caption row ABOVE the chart
                // (fixed height, so the chart never jumps while it shows).
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = 20.dp)) {
                    if (useOverlay) {
                        // The overlay says WHICH series was hit.
                        overlaySelection?.let { (series, point) ->
                            Text(
                                text = "${stringResource(series.labelRes)}  ·  " +
                                    "${bucketLabel(point.key, timeFrame)}  ·  " +
                                    formatAmountToString(point.value),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                        }
                    } else {
                        selectedPoint?.let { point ->
                            Text(
                                text = "${bucketLabel(point.key, timeFrame)}  ·  ${formatAmountToString(point.value)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                        }
                    }
                }
                if (useOverlay) {
                    ChartMultiLine(
                        grid = overlayGrid,
                        series = overlayAligned,
                        colors = overlayAligned.map { seriesColors.getValue(it.series) },
                        timeFrame = timeFrame,
                        labelColor = labelColor,
                        gridColor = gridColor,
                        a11yDescription = chartSummary,
                        onPointSelected = { overlaySelection = it },
                    )
                    if (overlayAligned.any { it.estimated > 0 }) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.chart_history_estimated_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    ChartLine(
                        points = points,
                        timeFrame = timeFrame,
                        estimatedCount = estimatedCount,
                        lineColor = lineColor,
                        labelColor = labelColor,
                        gridColor = gridColor,
                        a11yDescription = chartSummary,
                        onPointSelected = { selectedPoint = it },
                    )
                    if (estimatedCount > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.chart_history_estimated_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // The wallet scope row (under the panel, the M3 segment-row
        // precedent): the first chip restores the aggregate view, the rest
        // are the ledger's currencies (one per line of the wallet series).
        // Hidden when the ledger has no wallets at all (nothing to pick).
        if (walletData.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .selectableGroup()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(-SegmentedButtonDefaults.BorderWidth),
            ) {
                val totalChips = walletData.size + 1
                SeriesChip(
                    selected = activeScope == null,
                    onClick = {
                        onWalletScopeChanged(null)
                        selectedPoint = null
                        overlaySelection = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(0, totalChips),
                    label = stringResource(R.string.chart_wallet_total),
                )
                walletData.keys.forEachIndexed { index, currency ->
                    SeriesChip(
                        selected = activeScope == currency,
                        onClick = {
                            onWalletScopeChanged(currency)
                            selectedPoint = null
                            overlaySelection = null
                        },
                        shape = SegmentedButtonDefaults.itemShape(index + 1, totalChips),
                        label = currency,
                    )
                }
            }
        }
    }

    if (showRangeDialog) {
        ChartRangeDialog(
            today = today,
            minDate = firstActivity,
            initial = customRange,
            onDismiss = { showRangeDialog = false },
            onApply = { applied ->
                customRange = applied
                selectedPoint = null
                showRangeDialog = false
            },
        )
    }

    if (showValuesDialog) {
        ChartValuesDialog(
            series = a11ySeries,
            timeFrame = timeFrame,
            onDismiss = { showValuesDialog = false },
        )
    }
}

/** String resource for a series button (P/L reuses the card label). */
internal val ChartSeries.labelRes: Int
    get() = when (this) {
        ChartSeries.SPENT -> R.string.series_spent
        ChartSeries.VALUE -> R.string.series_portfolio_value
        ChartSeries.PL -> R.string.profit_loss
        ChartSeries.BONUS -> R.string.series_bonus
    }

/** String resource for a money-spent scope chip (mixed model). */
internal val SpendScope.labelRes: Int
    get() = when (this) {
        SpendScope.WALLET -> R.string.spend_scope_wallet
        SpendScope.CARD -> R.string.spend_scope_card
        SpendScope.BLENDED -> R.string.spend_scope_both
    }

// The frame row uses SHORT labels (W/M/Q/J + T/D) so the
// upcoming 6 h / 15 m intraday frames fit the same one row.
internal val TimeFrame.labelRes: Int
    get() = when (this) {
        TimeFrame.WEEK -> R.string.timeframe_week
        TimeFrame.MONTH -> R.string.timeframe_month
        TimeFrame.QUARTER -> R.string.timeframe_quarter
        TimeFrame.YEAR -> R.string.timeframe_year
        TimeFrame.DAY -> R.string.timeframe_day
        TimeFrame.HOURS_6 -> R.string.timeframe_6h
        TimeFrame.MINUTES_15 -> R.string.timeframe_15m
    }

internal val ChartRange.labelRes: Int
    get() = when (this) {
        ChartRange.ALL -> R.string.range_all
        ChartRange.THREE_MONTHS -> R.string.range_three_months
        ChartRange.SIX_MONTHS -> R.string.range_six_months
        ChartRange.ONE_YEAR -> R.string.range_one_year
        ChartRange.TWO_YEARS -> R.string.range_two_years
        ChartRange.FIVE_YEARS -> R.string.range_five_years
    }

/** Device-locale short date (range button + active-range label). */
internal fun shortDate(date: LocalDate): String =
    date.format(
        java.time.format.DateTimeFormatter.ofLocalizedDate(
            java.time.format.FormatStyle.SHORT,
        ),
    )
