package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.app.BankSummary
import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** The panel's one open overlay: the options sheet or one of its dialogs. */
internal enum class ChartSheet { OPTIONS, RANGE, BENCHMARK, VALUES, NET_WORTH_START }

/**
 * The chart panel's selection state (local UI state, resets on rotation;
 * the interval and the part are remembered per device). Every control
 * change goes through a method here, so the sheet and the panel share one
 * holder instead of a lambda per control.
 */
@Stable
internal class ChartPanelState(initialPart: ChartPart, initialFrame: TimeFrame) {
    /** The device's day; the panel can stay composed over midnight ([refreshToday]). */
    var today: LocalDate by mutableStateOf(LocalDate.now())
        private set

    fun refreshToday() {
        today = LocalDate.now()
    }

    /** The part the aggregate sums (crypto, securities or both). */
    var part by mutableStateOf(initialPart)
        private set
    var selectedSeries by mutableStateOf(ChartSeries.VALUE)
        private set

    /** The Σ toggle: spending and money put in as running totals from the ledger's start. */
    var spentCumulative by mutableStateOf(false)
        private set

    /** "All" draws the series overlaid; the single-series chips become visibility toggles. */
    var isAll by mutableStateOf(false)
        private set
    var allVisible by mutableStateOf<Set<ChartSeries>>(ChartSeries.entries.toHashSet())
        private set
    var range by mutableStateOf(ChartRange.ALL)
        private set
    var customRange by mutableStateOf<Pair<LocalDate, LocalDate>?>(null)
        private set

    /** The interval: the user's last pick, persisted (default DAY). */
    var savedFrame by mutableStateOf(initialFrame)
        private set

    /** The day the net worth's change counts from; null = the shown range's start. Remembered per device. */
    var netWorthFrom by mutableStateOf(runCatching { LocalDate.parse(UiPrefs.chartNetWorthFrom) }.getOrNull())
        private set

    /** The touched bucket (tooltip); null = nothing selected. */
    var selectedPoint by mutableStateOf<ChartPoint?>(null)

    /** The touched bucket in "All" mode (which series + which bucket). */
    var overlaySelection by mutableStateOf<Pair<ChartSeries, ChartPoint>?>(null)
    var sheet by mutableStateOf<ChartSheet?>(null)

    /** 1W / 1M draw intraday by themselves. */
    val autoFrame: TimeFrame? get() = autoIntradayFrame(savedFrame, range, customRange != null)

    /** The interval of every line but the spending's. */
    val timeFrame: TimeFrame get() = autoFrame ?: savedFrame

    /** The interval [series] is drawn at (null = a wallet's line or the overlay): spending never goes finer than a day. */
    fun frameOf(series: ChartSeries?): TimeFrame =
        if (series == ChartSeries.SPENT) savedFrame.takeIf { it.intradayFrame == null } ?: TimeFrame.DAY else timeFrame

    /** The visible span: the custom range wins over the preset row (presets are start-only limits). */
    val rangeStart: LocalDate? get() = customRange?.first ?: range.startDate(today)
    val rangeEnd: LocalDate? get() = customRange?.second

    fun clearSelection() {
        selectedPoint = null
        overlaySelection = null
    }

    fun toggleAll() {
        isAll = !isAll
        allVisible = ChartSeries.entries.toHashSet()
        clearSelection()
    }

    fun clickSeries(series: ChartSeries, offered: Collection<ChartSeries> = ChartSeries.entries) {
        // In All mode the last visible series can not be turned off (one the model does not offer is no other).
        if (isAll) {
            if (series in allVisible) {
                if (allVisible.any { it != series && it in offered }) allVisible = allVisible - series
            } else {
                allVisible = allVisible + series
            }
        } else {
            selectedSeries = series
        }
        clearSelection()
    }

    fun toggleCumulative() {
        spentCumulative = !spentCumulative
        clearSelection()
    }

    fun pickFrame(frame: TimeFrame) {
        savedFrame = frame
        UiPrefs.setChartInterval(frame.name)
        clearSelection()
    }

    fun pickPart(chipPart: ChartPart) {
        part = chipPart
        UiPrefs.chartPart = chipPart.name
        clearSelection()
    }

    fun pickPreset(r: ChartRange) {
        range = r
        customRange = null
        clearSelection()
    }

    fun applyCustomRange(applied: Pair<LocalDate, LocalDate>?) {
        customRange = applied
        clearSelection()
        sheet = null
    }

    fun applyNetWorthFrom(day: LocalDate?) {
        netWorthFrom = day
        UiPrefs.chartNetWorthFrom = day?.toString().orEmpty()
        sheet = null
    }

    fun open(next: ChartSheet) {
        sheet = next
    }

    fun close() {
        sheet = null
    }
}

@Composable
internal fun rememberChartPanelState(): ChartPanelState = remember {
    ChartPanelState(
        initialPart = runCatching { ChartPart.valueOf(UiPrefs.chartPart) }.getOrDefault(ChartPart.ALL),
        initialFrame = timeFrameFromStored(UiPrefs.chartInterval),
    )
}

/** A value and what it was built from. */
private class ChartStep<K, T>(val from: K, val value: T)

/** One part's daily money spent, tagged with the wallets it was read for; null = the core was busy. */
internal suspend fun partSpentOf(core: CoreSource, keys: Set<String>): Pair<Set<String>, List<DailyPoint>>? =
    coreOrBusy { keys to parsePartSpent(core.spentOf(keys, 0)) }

/** The sub-daily spent rows over the full ledger: every wallet, or only one part's; null = the core was busy. */
internal suspend fun subDailySpentOf(core: CoreSource, part: ChartPart, keys: Set<String>, windowSeconds: Int): List<String>? =
    coreOrBusy {
        if (part == ChartPart.ALL) core.subDailySpentSeries(windowSeconds, 0L) else core.spentOf(keys, windowSeconds)
    }

/** What the panel draws, derived from the inputs and the [ChartPanelState]. */
internal class ChartModel(
    val walletData: Map<String, List<WalletDay>>,
    /** Both crypto and securities held: the part chips are offered. */
    val partChoice: Boolean,
    val activePart: ChartPart,
    /** The series on offer ([offeredSeries]), the one drawn outside "All" mode and the ones drawn in it. */
    val offered: List<ChartSeries>,
    val selectedSeries: ChartSeries,
    val visible: Set<ChartSeries>,
    /** What the chart draws at; [autoFrame] = that interval, when a short range chose it by itself. */
    val timeFrame: TimeFrame,
    val autoFrame: TimeFrame?,
    /** The wallet scope the data contains (a stale stored scope reads as null). */
    val activeScope: String?,
    val firstActivity: LocalDate,
    /** The first day any line has data for (a bank account can start before the first coin). */
    val firstDay: LocalDate,
    val lastTxDate: LocalDate?,
    val nowTsSec: Long,
    val window: LongRange?,
    val frameSeries: Map<ChartSeries, Pair<List<ChartPoint>, Int>>,
    /** "All" mode: the overlay grid + the visible series on it (null outside All mode). */
    val overlay: Pair<List<String>, List<AlignedSeries>>?,
    /** The selected wallet's valued-balance line (null = no scope, or the intraday rows not loaded yet). */
    val walletLine: Pair<List<ChartPoint>, Int>?,
    /**
     * Every line per day over the whole history, flows as each day's own:
     * what a range's change is read from (EUR where [changeInEur]).
     */
    val dailySeries: Map<ChartSeries, Pair<List<ChartPoint>, Int>>,
    val benchmarkAllowed: Boolean,
    val benchmarkLine: List<Double?>?,
    val benchmarkChange: Double?,
    val benchmarkLoading: Boolean,
    /** [frameSeries] in EUR. */
    val frameEur: Map<ChartSeries, Pair<List<ChartPoint>, Int>> = emptyMap(),
    /** The daily frames' net-worth line over the whole history: why its first buckets are dashed. */
    val netWorthLine: NetWorthLine? = null,
    /** The bank data's salary level jumps (the net-worth line marks them). */
    val salaryJumps: List<FlowLines.Jump> = emptyList(),
    /** The card + bank spending of every day (EUR), and the flow months: the spending's comparisons. */
    val spending: List<DailyPoint> = emptyList(),
    val flowMonths: List<FlowLines.Month> = emptyList(),
) {
    /** Wallet mode keys off the scope, not the line: a loading wallet line keeps the chip selected. */
    val inWalletMode: Boolean get() = activeScope != null
}

/**
 * The panel's derivations. The price pass changes the inputs every few
 * hundred ms: everything that walks every wallet day or price point runs
 * off the main thread ([rememberOffMain] - the first frame in place, then
 * the previous value stays shown until the next one is ready).
 */
@Composable
internal fun rememberChartModel(
    state: ChartPanelState,
    dailySeries: List<String>,
    walletSeries: List<String>,
    uncostedSeries: List<String>,
    netWorthSeries: Pair<List<String>, List<String>>,
    spendingDays: List<String>,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    intraday: Map<String, IntradayHistory.IntradayData>,
    currentPrices: Map<String, Double>,
    walletScope: String?,
    onWalletScopeChanged: (String?) -> Unit,
    core: CoreSource,
): ChartModel {
    LifecycleResumeEffect(state) {
        state.refreshToday()
        onPauseOrDispose { }
    }
    val today = state.today
    val seriesData by rememberOffMain(dailySeries) { parseDailySeries(dailySeries) }
    // Keyed on the bank rows: a price re-post leaves them, an import moves them.
    val salaryJumps by produceState(emptyList<FlowLines.Jump>(), netWorthSeries.first) {
        value = coreOrBusy { core.salaryJumps() } ?: value
    }
    val flowMonths by produceState(emptyList<FlowLines.Month>(), netWorthSeries.first, state.selectedSeries == ChartSeries.SPENT) {
        if (state.selectedSeries == ChartSeries.SPENT) value = coreOrBusy { core.flowMonths() } ?: value
    }
    val spending by rememberOffMain(spendingDays, today) { denseSpending(parseSpendDays(spendingDays), today) }
    val walletData by rememberOffMain(walletSeries) { parseWalletSeries(walletSeries) }
    // The aggregate (all-wallets) chart keeps the card scope: the cash
    // wallets (EUR, USD, ...) are first-class per-wallet scope entries (face
    // value) and show up in the scope row, but they must not leak into the
    // aggregate value line - that line stays equal to the card / 4-line
    // total, which excludes every fiat wallet. The explicit filter is the
    // app-side scope decision (the core emits cash in the per-wallet family).
    val walletDataCryptoOnly = remember(walletData) { chartAggregateWallets(walletData) }
    // With only one kind held there is nothing to choose.
    val partChoice = remember(walletDataCryptoOnly) { hasBothChartParts(walletDataCryptoOnly.keys) }
    val activePart = if (partChoice) state.part else ChartPart.ALL
    val aggregateWallets = remember(walletDataCryptoOnly, activePart) {
        chartPartWallets(walletDataCryptoOnly, activePart)
    }
    // A part's own money spent (the core's total covers every wallet), so
    // its P/L is value minus what went into that part only.
    // Carries the wallets it was built for: right after a part switch the
    // previous part's answer is still held, and its spent must not be
    // drawn against the new part's value (P/L would mix the two).
    val partSpentDaily by produceState<Pair<Set<String>, List<DailyPoint>>?>(null, activePart, aggregateWallets.keys, dailySeries) {
        value = if (activePart == ChartPart.ALL) null else partSpentOf(core, aggregateWallets.keys) ?: value
    }
    val partSpent = partSpentDaily?.takeIf { it.first == aggregateWallets.keys }?.second
    val spentKnown = activePart == ChartPart.ALL || partSpent != null
    val aggregateSpent = if (activePart == ChartPart.ALL) seriesData[ChartSeries.INVESTED].orEmpty() else partSpent.orEmpty()
    // A re-parse replaces the ledger: a stored scope the new file does not
    // contain falls back to the aggregate view (and clears the stored
    // selection so a later file does not silently re-activate it).
    val activeScope = walletScope?.takeIf { currency -> walletData[currency] != null }
    LaunchedEffect(walletData) {
        if (activeScope == null && walletScope != null) onWalletScopeChanged(null)
    }
    // A line the model does not have (spending without a card or bank file,
    // or with a part chosen) falls back to the portfolio's value.
    val offered = remember(spending.isNotEmpty(), aggregateWallets.isNotEmpty(), activePart, state.isAll, state.timeFrame) {
        offeredSeries(spending.isNotEmpty(), aggregateWallets.isNotEmpty(), activePart, state.isAll, state.timeFrame)
    }
    val selectedSeries = state.selectedSeries.takeIf { it in offered } ?: ChartSeries.VALUE
    val visible = remember(offered, state.allVisible) {
        state.allVisible.intersect(offered.toSet()).ifEmpty { offered.toSet() }
    }
    val timeFrame = state.frameOf(selectedSeries.takeIf { activeScope == null && !state.isAll })
    val rangeStart = state.rangeStart
    val rangeEnd = state.rangeEnd
    // The custom range never goes before the first activity day.
    val firstActivity by rememberOffMain(seriesData, walletData) {
        (walletData.values.flatten().map { it.date } + seriesData.values.flatten().map { it.date }).minOrNull() ?: today
    }
    val priceSeriesMap by rememberOffMain(history) { history.mapValues { PriceSeries(it.value.points) } }
    // The last ledger transaction date - label-only (the intraday frames
    // do not anchor to it; see the note's "data until").
    val lastTxDate by rememberOffMain(walletData) { walletData.values.flatten().maxOfOrNull { it.date } }
    // Coins moved without a cost count at their day's close, as on the P/L card.
    val transferFlow by rememberOffMain(uncostedSeries, history, aggregateWallets.keys, currentPrices) {
        val legs = TransferCost.parse(uncostedSeries).filter { it.currency in aggregateWallets.keys }
        TransferCost.dailyFlows(legs, history.mapValues { it.value.points }, currentPrices).map { DailyPoint(it.first, it.second) }
    }
    // What the tile "Invested" counts, so the running total ends at it.
    // Each step names what it was built from: they follow a change of interval or part one after the other.
    val investedBuilt by rememberOffMain(aggregateSpent, transferFlow) { ChartStep(aggregateSpent, investedFlow(aggregateSpent, transferFlow)) }
    val invested = investedBuilt.value
    val historicalBuilt by rememberOffMain(aggregateWallets, priceSeriesMap, investedBuilt, timeFrame, currentPrices, today) {
        ChartStep(
            timeFrame to investedBuilt,
            historicalStockSeries(
                walletSeries = aggregateWallets,
                prices = priceSeriesMap,
                spentPoints = invested,
                frame = timeFrame,
                today = today,
                currentPrices = currentPrices,
            ),
        )
    }
    val historical = historicalBuilt.value
    // The INTRADAY frames (6 h / 15 m) are a TIME SPAN that ends at NOW
    // for every export - fresh or stale. An export can be older than the
    // frame window: the core's opening line for the carried position +
    // the flat-carry re-pricing cover that gap - the price axis is
    // independent of ledger activity. A range start narrows this span, or
    // widens it back to the cached intraday depth ([intradayWindow]).
    // [nowTsSec] is re-keyed on the data flowing into the chart (a
    // re-parse, the price pass publishing), not on a clock tick: day
    // rollover resolves on the next such recomposition (the same day-keyed
    // semantics as the price pass's cache).
    val nowTsSec = remember(walletData, history, intraday, today) {
        nowMs() / 1000L
    }
    val intradayFrame = timeFrame.intradayFrame
    // An intraday frame shows candles up to now: a pass from hours ago is
    // re-run (cheap - the daily caches answer, only the candles refetch).
    LaunchedEffect(intradayFrame) {
        if (intradayFrame != null) PriceHistoryPass.refreshIntradayIfStale()
    }
    // The oldest cached intraday point of the held symbols: how far a
    // range may widen the window back.
    val cachedDepthStart = remember(intraday, aggregateWallets) {
        aggregateWallets.keys
            .mapNotNull { intraday[it]?.points?.firstOrNull()?.first }
            .minOrNull()
    }
    // The visible intraday window: the frame's default span narrowed by
    // the active range. Null on the daily frames, OR when the narrowing
    // leaves no slot - the panel then shows the empty state and no note.
    val window = remember(nowTsSec, intradayFrame, rangeStart, rangeEnd, cachedDepthStart) {
        intradayFrame?.let { intradayWindow(nowTsSec, it, rangeStart, rangeEnd, cachedDepthStart) }
    }
    val fromEpoch = window?.first
    // The core sub-daily rows are fetched lazily here - the core replay is
    // in-memory and fast - keyed on the frame and a re-parse.
    // Carries the wallets it was read for: a part's cost without a new coin's would show it as gain.
    var subDailyRead by remember { mutableStateOf<Triple<Set<String>, Int, Pair<List<String>, List<String>>>?>(null) }
    val subDaily = subDailyRead?.takeIf {
        // ... and the slot width: 15-minute rows laid on the 6-hour window left most of it at 0.
        it.second == intradayFrame?.windowSeconds && (activePart == ChartPart.ALL || it.first == aggregateWallets.keys)
    }?.third
    LaunchedEffect(intradayFrame, walletSeries, fromEpoch, activePart, aggregateWallets.keys) {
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
        val spent = subDailySpentOf(core, activePart, aggregateWallets.keys, frame.windowSeconds) ?: return@LaunchedEffect
        subDailyRead = Triple(aggregateWallets.keys, frame.windowSeconds, spent to core.subDailyWalletSeries(frame.windowSeconds, cut))
    }
    val spentCumulative = state.spentCumulative
    // Every series in the display currency, each bucket at its own day's rate.
    val display by DisplayCurrency.state.collectAsState()
    // The core-built series of the current frame (see [aggregateFrameSeries]); the
    // intraday frames' stock series are computed for all series at once.
    // Net worth is the whole of it: offered without a part chosen. Its
    // day-level inputs (cash, bank, sheet) are parsed once here; the
    // intraday frames add them to the slot portfolio inside [frameSeries].
    val netWorthInputs by rememberOffMain(walletData, netWorthSeries, activePart) {
        val inputs = netWorthSeries
        if (activePart != ChartPart.ALL) {
            null
        } else {
            val snapshot = inputs.second.firstNotNullOfOrNull { NetWorthSnapshot.parse(it) }
            NetWorthInputs(
                eurCash = walletData["EUR"].orEmpty(),
                bank = BankSummary.parseSeries(inputs.first),
                sheetLines = inputs.second,
                sheetEmpty = snapshot == null || (snapshot.nonFinancialEur == 0.0 && snapshot.liabilitiesEur == 0.0),
            )
        }
    }
    val netWorthBuilt by rememberOffMain(historicalBuilt, netWorthInputs, timeFrame, today) {
        val inputs = netWorthInputs
        val line = if (inputs == null || timeFrame.intradayFrame != null) {
            null
        } else {
            netWorthSeries(
                value = historical.value,
                eurCash = inputs.eurCash,
                bank = inputs.bank,
                sheetLines = inputs.sheetLines,
                sheetEmpty = inputs.sheetEmpty,
                frame = timeFrame,
                today = today,
                estimatedValue = historical.estimatedCount,
            )
        }
        ChartStep(historicalBuilt, line)
    }
    val netWorth = netWorthBuilt.value
    val lastFrame = remember { arrayOf<Map<ChartSeries, Pair<List<ChartPoint>, Int>>>(emptyMap()) }
    // In EUR: gains and the benchmark are computed here, a rate that moved is neither a gain nor a payment.
    val frameEur by rememberOffMain(
        investedBuilt, spending, historicalBuilt, subDaily, transferFlow, timeFrame, window, nowTsSec, rangeStart, rangeEnd,
        spentCumulative, spentKnown, history, intraday, currentPrices, aggregateWallets, netWorthBuilt,
        netWorthInputs, today, aggregateSpent,
    ) {
        // Until every step has the new interval and part, the whole old line stays.
        val settled = investedBuilt.from == aggregateSpent && netWorthBuilt.from === historicalBuilt &&
            historicalBuilt.from.let { it.first == timeFrame && it.second === investedBuilt }
        if (!settled) return@rememberOffMain lastFrame[0]
        val sub = subDaily
        // The ledger's sub-daily cost plus the uncosted transfer legs, as on the daily frames.
        val subSpent = sub?.first?.let { withTransferFlow(it, transferFlow) }
        val frame = timeFrame.intradayFrame
        val intradayStock = if (frame == null || sub == null || subSpent == null || window == null) {
            null
        } else {
            intradaySeries(
                subSpentRows = subSpent,
                // The daily twin's wallets: the chosen part, never the EUR
                // buffer line.
                subWalletRows = sub.second.filter { it.substringBefore(';') in aggregateWallets },
                intraday = intraday.mapValues { it.value.points },
                daily = history.mapValues { it.value.points },
                livePrices = currentPrices,
                nowTsSec = nowTsSec,
                frame = frame,
                windowStart = window.first,
                windowEnd = window.last,
            )
        }
        aggregateFrameSeries(
            timeFrame = timeFrame,
            aggregateInvested = denseSpending(invested, today),
            historical = historical,
            intradayStock = intradayStock,
            subSpentRows = subSpent,
            window = window,
            nowTsSec = nowTsSec,
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            spentCumulative = spentCumulative,
            spentKnown = spentKnown,
        ).let { m ->
            if (spending.isEmpty() || frame != null) m
            else m + (ChartSeries.SPENT to (spendingLine(spending, timeFrame, spentCumulative, rangeStart, rangeEnd) to 0))
        }.let { m ->
            val inputs = netWorthInputs
            val line = netWorth
            when {
                intradayStock != null && inputs != null -> {
                    val slots = intradayNetWorthSeries(
                        value = intradayStock.value,
                        eurCash = inputs.eurCash,
                        bank = inputs.bank,
                        sheetLines = inputs.sheetLines,
                        sheetEmpty = inputs.sheetEmpty,
                        estimatedValue = intradayStock.estimatedCount,
                    )
                    if (slots.points.isEmpty()) m else m + (ChartSeries.NET_WORTH to (slots.points to slots.dashedCount))
                }
                line == null || line.points.isEmpty() -> m
                else -> m + (ChartSeries.NET_WORTH to limitRange(line.points, line.dashedCount, timeFrame, rangeStart, rangeEnd))
            }
        }.also { lastFrame[0] = it }
    }
    val frameSeries by rememberOffMain(frameEur, display) {
        frameEur.mapValues { (_, v) -> v.first.inDisplayCurrency() to v.second }
    }
    val dailySeries by rememberOffMain(
        historicalBuilt, aggregateWallets, priceSeriesMap, invested, spending, currentPrices, timeFrame, spentKnown, display, netWorthInputs, today,
    ) {
        val stock = if (historicalBuilt.from.first == TimeFrame.DAY) {
            historical
        } else {
            historicalStockSeries(aggregateWallets, priceSeriesMap, invested, TimeFrame.DAY, today, currentPrices)
        }
        val lines = aggregateFrameSeries(
            timeFrame = TimeFrame.DAY,
            aggregateInvested = denseSpending(invested, today),
            historical = stock,
            intradayStock = null,
            subSpentRows = null,
            window = null,
            nowTsSec = 0L,
            rangeStart = null,
            rangeEnd = null,
            spentCumulative = false,
            spentKnown = spentKnown,
        ).toMutableMap()
        if (spending.isNotEmpty()) lines[ChartSeries.SPENT] = spendingLine(spending, TimeFrame.DAY, false, null, null) to 0
        netWorthInputs?.let { inputs ->
            val line = netWorthSeries(
                value = stock.value,
                eurCash = inputs.eurCash,
                bank = inputs.bank,
                sheetLines = inputs.sheetLines,
                sheetEmpty = inputs.sheetEmpty,
                frame = TimeFrame.DAY,
                today = today,
                estimatedValue = stock.estimatedCount,
            )
            lines[ChartSeries.NET_WORTH] = line.points to line.estimatedCount
        }
        lines.mapValues { (s, v) -> (if (s.changeInEur) v.first else v.first.inDisplayCurrency()) to v.second }
    }
    val isAll = state.isAll
    val overlay by rememberOffMain(frameSeries, visible, isAll, spentCumulative) {
        if (!isAll) {
            null
        } else {
            // A line that is not known (yet) is left out: zeros would read as its figures.
            alignOverlay(
                visible.mapNotNull { s ->
                    frameSeries[s]?.let { (pts, est) -> OverlaySeries(s, pts, est, flow = s.isFlow && !spentCumulative) }
                },
            )
        }
    }
    val walletLine by rememberOffMain(
        walletData, priceSeriesMap, subDaily, history, intraday, currentPrices,
        nowTsSec, window, timeFrame, rangeStart, rangeEnd, activeScope, display,
    ) {
        activeScope?.let { scope ->
            walletFrameLine(
                scope = scope,
                timeFrame = timeFrame,
                walletData = walletData,
                prices = priceSeriesMap,
                subWalletRows = subDaily?.second,
                intraday = intraday.mapValues { it.value.points },
                daily = history.mapValues { it.value.points },
                currentPrices = currentPrices,
                nowTsSec = nowTsSec,
                window = window,
                today = today,
                rangeStart = rangeStart,
                rangeEnd = rangeEnd,
            )?.let { it.first.inDisplayCurrency() to it.second }
        }
    }
    // ---- Benchmark (the VALUE line on the daily frames only) ----
    val benchmark = BenchmarkChoice.symbol
    val benchmarkAllowed = activeScope == null && !isAll && selectedSeries == ChartSeries.VALUE && intradayFrame == null
    val benchmarkDays = (today.toEpochDays() - firstActivity.toEpochDays() + 1).toInt().coerceAtLeast(1)
    // Keyed on the benchmark's own series, not the whole map: every pass
    // publish replaces the map, and a stock ticker (never in the pass)
    // would be re-resolved on each one.
    // Named after its symbol: while the next one loads, the old closes must not stand under the new name.
    val benchmarkRead by produceState<Pair<String, List<Pair<Long, Double>>?>?>(null, benchmark, history[benchmark], benchmarkAllowed) {
        value = if (benchmark.isEmpty() || !benchmarkAllowed) null else benchmark to benchmarkPrices(benchmark, history, benchmarkDays)
    }
    val benchmarkDaily = benchmarkRead?.takeIf { it.first == benchmark }?.second
    // No closes: a coin can still arrive with the running pass, a ticker has had its answer.
    val benchmarkLoading = benchmarkDaily == null &&
        (benchmarkRead?.first != benchmark || !ChartBenchmark.looksLikeStock(benchmark) && PriceHistoryPass.running.value)
    val (valuePoints, valueEstimated) = frameEur[ChartSeries.VALUE] ?: (emptyList<ChartPoint>() to 0)
    val profitPoints = frameEur[ChartSeries.PL]?.first.orEmpty()
    // The line and the benchmark's own change; off the main thread: a day grid over years is thousands of buckets.
    val benchmarkDrawn by produceState<Pair<List<Double?>, Double?>?>(null, valuePoints, profitPoints, benchmarkDaily, timeFrame, benchmarkAllowed, display) {
        val daily = benchmarkDaily
        value = if (!benchmarkAllowed || daily == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                val line = ChartBenchmark.line(valuePoints, daily, timeFrame, profitPoints, valueEstimated)
                // Drawn next to the portfolio: each bucket at its own day's rate, like that line.
                val shown = line.mapIndexed { i, eur ->
                    eur?.let { listOf(ChartPoint(valuePoints[i].key, it)).inDisplayCurrency().single().value }
                }
                shown to ChartBenchmark.change(line, valuePoints, daily, timeFrame)
            }
        }
    }
    // The views index it by point: a line of the previous range must not meet the new points.
    val benchmarkLine = benchmarkDrawn?.first?.takeIf { it.size == valuePoints.size }
    return ChartModel(
        walletData = walletData,
        partChoice = partChoice,
        activePart = activePart,
        offered = offered,
        selectedSeries = selectedSeries,
        visible = visible,
        timeFrame = timeFrame,
        autoFrame = state.autoFrame.takeIf { it == timeFrame },
        activeScope = activeScope,
        firstActivity = firstActivity,
        firstDay = spending.firstOrNull()?.date?.let { minOf(it, firstActivity) } ?: firstActivity,
        lastTxDate = lastTxDate,
        nowTsSec = nowTsSec,
        window = window,
        frameSeries = frameSeries,
        overlay = overlay,
        walletLine = walletLine,
        dailySeries = dailySeries,
        benchmarkAllowed = benchmarkAllowed,
        benchmarkLine = benchmarkLine,
        benchmarkChange = benchmarkDrawn?.second,
        benchmarkLoading = benchmarkLoading,
        frameEur = frameEur,
        netWorthLine = netWorth,
        salaryJumps = salaryJumps,
        spending = spending,
        flowMonths = flowMonths,
    )
}
